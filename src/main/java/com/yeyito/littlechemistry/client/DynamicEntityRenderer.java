package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntityMovement;
import com.yeyito.littlechemistry.content.DynamicEntityVisualProfile;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.animal.cow.CowModel;
import net.minecraft.client.model.animal.fish.CodModel;
import net.minecraft.client.model.animal.pig.PigModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.blaze.BlazeModel;
import net.minecraft.client.model.monster.spider.SpiderModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.AABB;
import com.yeyito.littlechemistry.content.DynamicRigSource;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Renders authored cuboids or a generated skin on one of the fixed animated vanilla model profiles. */
public final class DynamicEntityRenderer extends MobRenderer<DynamicCarrierEntity, DynamicEntityRenderState,
		EntityModel<? super DynamicEntityRenderState>> {
	private final EntityModel<DynamicEntityRenderState> emptyModel;
	private final Map<DynamicEntityVisualProfile, EntityModel<? super DynamicEntityRenderState>> vanillaModels;

	public DynamicEntityRenderer(EntityRendererProvider.Context context) {
		this(context, emptyModel());
	}

	private DynamicEntityRenderer(EntityRendererProvider.Context context,
			EntityModel<DynamicEntityRenderState> emptyModel) {
		super(context, emptyModel, 0.5F);
		this.emptyModel = emptyModel;
		EnumMap<DynamicEntityVisualProfile, EntityModel<? super DynamicEntityRenderState>> models =
				new EnumMap<>(DynamicEntityVisualProfile.class);
		models.put(DynamicEntityVisualProfile.ZOMBIE,
				new HumanoidModel<DynamicEntityRenderState>(context.bakeLayer(ModelLayers.ZOMBIE)));
		models.put(DynamicEntityVisualProfile.SKELETON,
				new HumanoidModel<DynamicEntityRenderState>(context.bakeLayer(ModelLayers.SKELETON)));
		models.put(DynamicEntityVisualProfile.ENDERMAN,
				new HumanoidModel<DynamicEntityRenderState>(context.bakeLayer(ModelLayers.ENDERMAN)));
		models.put(DynamicEntityVisualProfile.COW, new CowModel(context.bakeLayer(ModelLayers.COW)));
		models.put(DynamicEntityVisualProfile.PIG, new PigModel(context.bakeLayer(ModelLayers.PIG)));
		models.put(DynamicEntityVisualProfile.SPIDER, new SpiderModel(context.bakeLayer(ModelLayers.SPIDER)));
		models.put(DynamicEntityVisualProfile.CREEPER,
				new CreeperProfileModel(context.bakeLayer(ModelLayers.CREEPER)));
		models.put(DynamicEntityVisualProfile.BLAZE, new BlazeModel(context.bakeLayer(ModelLayers.BLAZE)));
		models.put(DynamicEntityVisualProfile.COD, new CodModel(context.bakeLayer(ModelLayers.COD)));
		this.vanillaModels = Map.copyOf(models);
		addLayer(new GlowLayer(this));
	}

	/** Glow layer over a vanilla-profile skin or a rig skin, drawn with the same posed model. */
	private static final class GlowLayer extends net.minecraft.client.renderer.entity.layers.RenderLayer<
			DynamicEntityRenderState, EntityModel<? super DynamicEntityRenderState>> {
		GlowLayer(DynamicEntityRenderer renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector nodes, int light, DynamicEntityRenderState state,
				float yRot, float xRot) {
			if (state.glows == null || state.isInvisible || state.modelTextureHash.isEmpty()
					|| !(state.profile.usesVanillaModel() || state.profile == DynamicEntityVisualProfile.RIG)) return;
			Float intensity = state.glows.get(state.modelTextureHash);
			if (intensity == null) return;
			var glow = RenderFxClient.glow(DynamicContentCatalog.find(state.contentName), state.modelTextureHash);
			if (glow != null) RenderFxDraw.submitModel(nodes, 2, getParentModel(), state, poseStack, glow, intensity,
					state.outlineColor);
		}
	}

	@Override
	public void submit(DynamicEntityRenderState state, PoseStack poseStack, SubmitNodeCollector nodes,
			CameraRenderState camera) {
		var definition = DynamicContentCatalog.find(state.contentName);
		boolean ready = definition != null && definition.type() == DynamicContentType.ENTITY
				&& definition.entityModel() != null
				&& RuntimeTextureStore.areTexturesReady(definition.entityModel().textureHashes());
		EntityModel<? super DynamicEntityRenderState> selected = ready && state.profile.usesVanillaModel()
				? vanillaModels.get(state.profile) : emptyModel;
		if (ready && definition.entityModel().usesRig()) {
			selected = DynamicRigEntityModels.find(definition.name(), definition.entityModel()).model;
		}
		this.model = selected == null ? emptyModel : selected;
		super.submit(state, poseStack, nodes, camera);
		com.yeyito.littlechemistry.client.screen.DisplayRendering.submit(state.displays, poseStack, nodes, camera);
		if (!ready || state.profile.usesVanillaModel() || state.profile == DynamicEntityVisualProfile.RIG
				|| (state.isInvisible && !state.appearsGlowing())) return;

		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, 180.0F - state.bodyRot);
		tiltVehicle(state, poseStack);
		if (state.flying) {
			poseStack.translate(0.0F, Mth.sin(state.ageInTicks * 0.15F) * 0.05F, 0.0F);
		}
		poseStack.scale(state.logicalWidth * state.ageScale, state.logicalHeight * state.ageScale,
				state.logicalWidth * state.ageScale);
		poseStack.translate(-0.5F, 0.0F, -0.5F);
		int order = 0;
			for (var texture : definition.entityModel().textures()) {
				String textureId = texture.id();
				var textureLocation = RuntimeTextureStore.texture(texture.hash());
				if (!state.isInvisible) {
					nodes.order(order++).submitCustomGeometry(poseStack,
							DynamicTranslucency.entity(texture.hash(), textureLocation),
							(pose, vertices) -> renderGeometry(definition.entityModel().geometry(), textureId,
									pose, vertices, state.lightCoords));
					Float intensity = state.glows == null ? null : state.glows.get(texture.hash());
					var glow = intensity == null ? null : RenderFxClient.glow(definition, texture.hash());
					if (glow != null) RenderFxDraw.submit(nodes, order++, poseStack, glow, intensity,
							(pose, vertices) -> renderGeometry(definition.entityModel().geometry(), textureId,
									pose, vertices, state.lightCoords));
				} else if (!state.isInvisibleToPlayer) {
					nodes.order(order++).submitCustomGeometry(poseStack,
							RenderTypes.entityTranslucentCull(textureLocation),
							(pose, vertices) -> renderGeometry(definition.entityModel().geometry(), textureId,
									pose, vertices, state.lightCoords));
				}
				if (state.appearsGlowing()) {
					nodes.order(order++).submitCustomGeometry(poseStack,
							RenderTypes.outline(textureLocation),
							(pose, vertices) -> renderGeometry(definition.entityModel().geometry(), textureId,
									pose, new OutlineVertexConsumer(vertices, state.outlineColor), state.lightCoords));
			}
		}
		poseStack.popPose();
	}

	@Override
	public Identifier getTextureLocation(DynamicEntityRenderState state) {
		return state.modelTextureHash.isEmpty()
				? MissingTextureAtlasSprite.getLocation()
				: RuntimeTextureStore.texture(state.modelTextureHash);
	}

	@Override
	public DynamicEntityRenderState createRenderState() {
		return new DynamicEntityRenderState();
	}

	@Override
	public void extractRenderState(DynamicCarrierEntity entity, DynamicEntityRenderState state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, this.itemModelResolver);
		state.contentName = entity.contentName();
		var definition = entity.definition();
		state.displays = definition == null || definition.screens() == null ? null
				: com.yeyito.littlechemistry.client.screen.DisplayRendering.entity(entity, definition,
						net.minecraft.util.Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot),
						net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position(), partialTick);
		state.flying = definition != null && definition.entity().movement() == DynamicEntityMovement.FLYING;
		state.logicalWidth = definition == null ? 1.0F : definition.entity().width();
		state.logicalHeight = definition == null ? 1.0F : definition.entity().height();
		boolean vehicle = entity instanceof com.yeyito.littlechemistry.content.DynamicVehicleEntity;
		state.vehiclePitch = vehicle ? entity.getXRot(partialTick) : 0.0F;
		state.vehicleRoll = vehicle ? ((com.yeyito.littlechemistry.content.DynamicVehicleEntity) entity).roll(partialTick)
				: 0.0F;
		state.profile = definition == null || definition.entityModel() == null
				? DynamicEntityVisualProfile.CUSTOM : definition.entityModel().profile();
		state.modelTextureHash = definition == null || definition.entityModel() == null
				? "" : definition.entityModel().primaryTexture().hash();
		if (state.profile == DynamicEntityVisualProfile.RIG) extractRigSources(entity, state, partialTick);
		if (!vehicle) CreaturePose.extractTilt(entity, state, partialTick);
		state.glows = RenderFxDraw.intensities(definition, RenderFxDraw.seed(entity.getUUID().getLeastSignificantBits()),
				entity::syncedState);
	}

	/** Fills the animation inputs documented on {@link DynamicRigSource}. */
	private static void extractRigSources(DynamicCarrierEntity entity, DynamicEntityRenderState state, float partialTick) {
		double[] sources = state.rigSources;
		java.util.Arrays.fill(sources, 0.0);
		double dx = entity.getX() - entity.xo;
		double dz = entity.getZ() - entity.zo;
		sources[DynamicRigSource.TIME.slot()] = state.ageInTicks / 20.0;
		sources[DynamicRigSource.WALK.slot()] = state.walkAnimationPos;
		sources[DynamicRigSource.WALK_AMOUNT.slot()] = state.walkAnimationSpeed;
		sources[DynamicRigSource.IDLE.slot()] = 1.0 - Math.min(1.0F, state.walkAnimationSpeed);
		sources[DynamicRigSource.SPEED.slot()] = Math.sqrt(dx * dx + dz * dz) * 20.0;
		sources[DynamicRigSource.VERTICAL_SPEED.slot()] = (entity.getY() - entity.yo) * 20.0;
		sources[DynamicRigSource.ON_GROUND.slot()] = entity.onGround() ? 1 : 0;
		sources[DynamicRigSource.IN_WATER.slot()] = entity.isInWater() ? 1 : 0;
		sources[DynamicRigSource.RIDDEN.slot()] = entity.isVehicle() ? 1 : 0;
		sources[DynamicRigSource.ATTACK.slot()] = state.swingAnimation;
		sources[DynamicRigSource.HURT.slot()] = entity.hurtTime > 0
				? Math.max(0.0, (entity.hurtTime - partialTick) / Math.max(1, entity.hurtDuration)) : 0.0;
		sources[DynamicRigSource.DYING.slot()] = state.deathTime / 20.0;
		sources[DynamicRigSource.HEAD_YAW.slot()] = state.yRot;
		sources[DynamicRigSource.HEAD_PITCH.slot()] = state.xRot;
		sources[DynamicRigSource.AGGRESSIVE.slot()] = entity.isAggressive() ? 1 : 0;
		CreaturePose.extractSources(entity, sources);
		try {
			Float angle = entity.level().environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE,
					entity.position());
			sources[DynamicRigSource.DAY_TIME.slot()] = angle == null ? 0 : angle / 360.0;
		} catch (RuntimeException ignored) {
			// Environment attributes are unavailable while a level is still loading.
		}
		entity.copyRigStates(sources, DynamicRigSource.COUNT);
	}

	@Override
	protected AABB getBoundingBoxForCulling(DynamicCarrierEntity entity, float partialTicks) {
		AABB box = super.getBoundingBoxForCulling(entity, partialTicks);
		var definition = entity.definition();
		if (definition == null || definition.entityModel() == null || !definition.entityModel().usesRig()) return box;
		var rig = DynamicRigEntityModels.find(definition.name(), definition.entityModel());
		// Models are free of the hitbox; animation may swing parts further, so pad the rest-pose extent.
		double radius = rig.radius * 1.25 + 0.5;
		return box.minmax(new AABB(entity.getX() - radius, entity.getY() + Math.min(0, rig.bottom) - 0.5,
				entity.getZ() - radius, entity.getX() + radius, entity.getY() + rig.top + 0.5, entity.getZ() + radius));
	}

	/** Vanilla-model and rig paths get the same tilt through the living-entity rotations. */
	@Override
	protected void setupRotations(DynamicEntityRenderState state, PoseStack poseStack, float bodyRot,
			float entityScale) {
		super.setupRotations(state, poseStack, bodyRot, entityScale);
		tiltVehicle(state, poseStack);
	}

	/** Native vehicles pitch and bank the whole model about its center; the model's front is -z after the yaw. */
	private static void tiltVehicle(DynamicEntityRenderState state, PoseStack poseStack) {
		if (state.vehiclePitch == 0.0F && state.vehicleRoll == 0.0F) return;
		float center = state.logicalHeight * 0.5F;
		poseStack.translate(0.0F, center, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -state.vehiclePitch);
		poseStack.rotateDegrees(Axis.ZP, -state.vehicleRoll);
		poseStack.translate(0.0F, -center, 0.0F);
	}

	@Override
	protected void scale(DynamicEntityRenderState state, PoseStack poseStack) {
		if (state.ageScale != 1.0F) poseStack.scale(state.ageScale, state.ageScale, state.ageScale);
		if (!state.profile.usesVanillaModel()) return;
		float horizontal = state.logicalWidth / state.profile.nativeWidth();
		float vertical = state.logicalHeight / state.profile.nativeHeight();
		poseStack.scale(horizontal, vertical, horizontal);
	}

	@Override
	protected float getShadowRadius(DynamicEntityRenderState state) {
		return Math.min(4.0F, state.logicalWidth * 0.5F * state.ageScale);
	}

	private static EntityModel<DynamicEntityRenderState> emptyModel() {
		return new EntityModel<>(new ModelPart(List.of(), Map.of())) {
		};
	}

	private static void renderGeometry(com.yeyito.littlechemistry.content.DynamicBlockModel model,
			String textureId, PoseStack.Pose pose, VertexConsumer vertices, int light) {
		DynamicBlockModelRenderer.render(com.yeyito.littlechemistry.content.DynamicBlockShape.CUSTOM,
				model, textureId, pose, vertices, light, OverlayTexture.NO_OVERLAY, true, true, true, true);
	}

	/** Custom geometry nodes have no separate outline-color field, so carry the team's color in each vertex. */
	private record OutlineVertexConsumer(VertexConsumer delegate, int outlineColor) implements VertexConsumer {
		@Override public VertexConsumer addVertex(float x, float y, float z) {
			delegate.addVertex(x, y, z);
			return this;
		}

		@Override public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			delegate.setColor(outlineColor);
			return this;
		}

		@Override public VertexConsumer setColor(int color) {
			delegate.setColor(outlineColor);
			return this;
		}

		@Override public VertexConsumer setUv(float u, float v) {
			delegate.setUv(u, v);
			return this;
		}

		@Override public VertexConsumer setUv1(int u, int v) {
			delegate.setUv1(u, v);
			return this;
		}

		@Override public VertexConsumer setUv2(int u, int v) {
			delegate.setUv2(u, v);
			return this;
		}

		@Override public VertexConsumer setUv3(float u, float v) {
			delegate.setUv3(u, v);
			return this;
		}

		@Override public VertexConsumer setNormal(float x, float y, float z) {
			delegate.setNormal(x, y, z);
			return this;
		}

		@Override public VertexConsumer setLineWidth(float width) {
			delegate.setLineWidth(width);
			return this;
		}
	}

	/** The creeper layer has vanilla quadruped part names, so the shared gait applies directly. */
	private static final class CreeperProfileModel extends QuadrupedModel<DynamicEntityRenderState> {
		private CreeperProfileModel(ModelPart root) {
			super(root);
		}
	}
}
