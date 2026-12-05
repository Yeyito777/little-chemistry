package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEntityObjects;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicPlayerForm;
import com.yeyito.littlechemistry.content.DynamicPlayerPose;
import com.yeyito.littlechemistry.content.DynamicPlayerShape;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.player.ActiveForm;
import com.yeyito.littlechemistry.player.PlayerFormData;
import com.yeyito.littlechemistry.player.PlayerFormRuntime;
import com.yeyito.littlechemistry.player.PlayerFormState;
import com.yeyito.littlechemistry.player.mixin.client.WalkAnimationStateAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Draws player forms on every client: poses layered onto {@link PlayerModel} after vanilla's animation, body add-ons as
 * a render layer that follows the posed parts, transformations as the shape's own entity renderer (a client-only
 * puppet entity copying the player's motion) or an inline rig, and first-person hand transforms. Everything is read
 * from the render state, which {@link #extract} fills once per frame per player from the synced form state.
 */
public final class PlayerFormRendering {
	public static final RenderStateDataKey<Frame> FRAME = RenderStateDataKey.create(() -> "little_chemistry:player_form");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final Map<String, Compiled> COMPILED = new HashMap<>();
	private static final Map<UUID, Puppet> PUPPETS = new HashMap<>();
	private static final Set<String> BROKEN_SHAPES = new HashSet<>();
	private static final float[] PART = new float[9];
	private static int nextPuppetId = -0x40000000;

	private PlayerFormRendering() {
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) helper.register(new AddOnLayer(avatar));
		});
	}

	/** Called when the catalog or the level changes. */
	public static synchronized void clear() {
		COMPILED.clear();
		PUPPETS.clear();
		BROKEN_SHAPES.clear();
	}

	/** One player's forms for one frame. */
	public static final class Frame {
		final List<Piece> poses = new ArrayList<>(1);
		final List<Piece> firstPerson = new ArrayList<>(1);
		final List<AddOnPiece> addOns = new ArrayList<>(1);
		DynamicPlayerPose.FirstPersonArms arms = DynamicPlayerPose.FirstPersonArms.VANILLA;
		EntityRenderState shapeState;
		RigShape rigShape;

		boolean hasShape() {
			return shapeState != null || rigShape != null;
		}
	}

	record Piece(DynamicPlayerPose.Compiled pose, float[] out) {
	}

	record AddOnPiece(AddOns addOns, double[] sources) {
	}

	record RigShape(DynamicRigEntityModels.Entry entry, DynamicEntityRenderState state, String skinHash) {
	}

	/** Compiled per definition object, rebuilt when the definition is replaced. */
	private static final class Compiled {
		final DynamicContentDefinition definition;
		final DynamicPlayerPose.Compiled pose;
		final AddOns addOns;

		Compiled(DynamicContentDefinition definition) {
			this.definition = definition;
			DynamicPlayerForm form = definition.playerForm();
			pose = form.pose() == null ? null : form.pose().compile();
			addOns = form.addOns() == null ? null : new AddOns(form);
		}
	}

	private static synchronized Compiled compiled(DynamicContentDefinition definition) {
		Compiled compiled = COMPILED.get(definition.name());
		if (compiled == null || compiled.definition != definition) {
			compiled = new Compiled(definition);
			COMPILED.put(definition.name(), compiled);
		}
		return compiled;
	}

	// ---------------------------------------------------------------- extraction

	/** End of {@code AvatarRenderer.extractRenderState}: the frame for this player, or nothing when no form is on. */
	public static void extract(Avatar avatar, AvatarRenderState state, float partialTicks) {
		state.setData(FRAME, null);
		if (!(avatar instanceof Player player)) return;
		PlayerFormState forms = PlayerFormRuntime.state(player);
		if (forms == null || forms.active().isEmpty()) return;
		try {
			state.setData(FRAME, build(player, state, forms, partialTicks));
		} catch (RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not draw player forms for {}", player.getPlainTextName(), failure);
		}
	}

	private static Frame build(Player player, AvatarRenderState state, PlayerFormState forms, float partialTicks) {
		Frame frame = new Frame();
		double[] base = baseSources(player, state, partialTicks);
		PlayerFormData data = PlayerFormRuntime.data(player);
		long gameTime = player.level().getGameTime();
		for (ActiveForm active : forms.active()) {
			Compiled compiled = compiled(active.definition());
			base[DynamicRigSource.FORM_TIME.slot()] = Math.max(0, (gameTime - active.since() + partialTicks) / 20.0);
			if (compiled.pose != null) {
				DynamicPlayerPose pose = compiled.pose.pose();
				double[] sources = sources(compiled.pose.sourceCount(), base, pose.states(), data, active.name());
				if (pose.hasThirdPerson()) {
					float[] out = compiled.pose.newOutput();
					compiled.pose.evaluate(sources, out);
					frame.poses.add(new Piece(compiled.pose, out));
				}
				if (pose.hasFirstPerson()) {
					sources[DynamicRigSource.FIRST_PERSON.slot()] = 1;
					float[] out = compiled.pose.newOutput();
					compiled.pose.evaluate(sources, out);
					frame.firstPerson.add(new Piece(compiled.pose, out));
				}
				if (pose.firstPersonArms() != DynamicPlayerPose.FirstPersonArms.VANILLA) frame.arms = pose.firstPersonArms();
			}
			if (compiled.addOns != null && RuntimeTextureStore.areTexturesReady(Set.of(compiled.addOns.skinHash))) {
				DynamicRig rig = active.form().addOns();
				frame.addOns.add(new AddOnPiece(compiled.addOns,
						sources(DynamicRigSource.COUNT + rig.states().size(), base, rig.states(), data, active.name())));
			}
		}
		ActiveForm shape = forms.shape();
		if (shape != null && !state.isSpectator) {
			buildShape(frame, player, state, shape, data, base, partialTicks);
			if (frame.hasShape() && frame.arms == DynamicPlayerPose.FirstPersonArms.VANILLA) {
				frame.arms = DynamicPlayerPose.FirstPersonArms.HIDDEN;
			}
		}
		return frame;
	}

	private static double[] baseSources(Player player, AvatarRenderState state, float partialTicks) {
		double[] sources = new double[DynamicRigSource.COUNT];
		double dx = player.getX() - player.xo;
		double dz = player.getZ() - player.zo;
		sources[DynamicRigSource.TIME.slot()] = state.ageInTicks / 20.0;
		sources[DynamicRigSource.WALK.slot()] = state.walkAnimationPos;
		sources[DynamicRigSource.WALK_AMOUNT.slot()] = state.walkAnimationSpeed;
		sources[DynamicRigSource.IDLE.slot()] = 1.0 - Math.min(1.0F, state.walkAnimationSpeed);
		sources[DynamicRigSource.SPEED.slot()] = Math.sqrt(dx * dx + dz * dz) * 20.0;
		sources[DynamicRigSource.VERTICAL_SPEED.slot()] = (player.getY() - player.yo) * 20.0;
		sources[DynamicRigSource.ON_GROUND.slot()] = player.onGround() ? 1 : 0;
		sources[DynamicRigSource.IN_WATER.slot()] = state.isInWater ? 1 : 0;
		sources[DynamicRigSource.ATTACK.slot()] = state.swingAnimation;
		sources[DynamicRigSource.HURT.slot()] = player.hurtTime > 0
				? Math.max(0.0, (player.hurtTime - partialTicks) / Math.max(1, player.hurtDuration)) : 0.0;
		sources[DynamicRigSource.HEAD_YAW.slot()] = state.yRot;
		sources[DynamicRigSource.HEAD_PITCH.slot()] = state.xRot;
		sources[DynamicRigSource.SNEAKING.slot()] = state.isCrouching ? 1 : 0;
		sources[DynamicRigSource.GLIDING.slot()] = state.isFallFlying ? 1 : 0;
		sources[DynamicRigSource.USING.slot()] = state.isUsingItem ? 1 : 0;
		sources[DynamicRigSource.USE_TIME.slot()] = state.isUsingItem ? state.ticksUsingItem / 20.0 : 0;
		sources[DynamicRigSource.SPRINTING.slot()] = player.isSprinting() ? 1 : 0;
		sources[DynamicRigSource.SWIMMING.slot()] = state.isVisuallySwimming ? 1 : 0;
		sources[DynamicRigSource.FLYING.slot()] = player.getAbilities().flying ? 1 : 0;
		try {
			Float angle = player.level().environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, player.position());
			sources[DynamicRigSource.DAY_TIME.slot()] = angle == null ? 0 : angle / 360.0;
		} catch (RuntimeException ignored) {
			// Environment attributes are unavailable while a level is still loading.
		}
		return sources;
	}

	private static double[] sources(int count, double[] base, List<String> states, PlayerFormData data, String content) {
		double[] sources = new double[count];
		System.arraycopy(base, 0, sources, 0, Math.min(base.length, count));
		for (int index = 0; index < states.size() && DynamicRigSource.COUNT + index < count; index++) {
			sources[DynamicRigSource.COUNT + index] = data.state(content, states.get(index));
		}
		return sources;
	}

	// ---------------------------------------------------------------- poses

	/** End of {@code PlayerModel.setupAnim} (the body and the player's armor models): layer each form's pose on. */
	public static void applyPose(PlayerModel model, AvatarRenderState state) {
		Frame frame = state.getData(FRAME);
		if (frame == null || frame.poses.isEmpty()) return;
		ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
		DynamicPlayerPose.Part[] names = DynamicPlayerPose.Part.values();
		for (int index = 0; index < parts.length; index++) {
			ModelPart part = parts[index];
			boolean touched = false;
			for (Piece piece : frame.poses) {
				if (!piece.pose().touches(names[index])) continue;
				if (!touched) {
					read(part, PART);
					touched = true;
				}
				piece.pose().layer(names[index], piece.out(), PART);
			}
			if (touched) write(PART, part);
		}
	}

	private static void read(ModelPart part, float[] target) {
		target[0] = part.xRot;
		target[1] = part.yRot;
		target[2] = part.zRot;
		target[3] = part.x;
		target[4] = part.y;
		target[5] = part.z;
		target[6] = part.xScale;
		target[7] = part.yScale;
		target[8] = part.zScale;
	}

	private static void write(float[] source, ModelPart part) {
		part.xRot = source[0];
		part.yRot = source[1];
		part.zRot = source[2];
		part.x = source[3];
		part.y = source[4];
		part.z = source[5];
		part.xScale = source[6];
		part.yScale = source[7];
		part.zScale = source[8];
	}

	// ---------------------------------------------------------------- first person

	/** The local player's frame as the first-person renderer sees it. */
	public static Frame frame(AvatarRenderState state) {
		return state == null ? null : state.getData(FRAME);
	}

	/** Moves one first-person hand (arm and item) through the hand, in screen space. */
	public static void transformHand(Frame frame, HumanoidArm arm, PoseStack poseStack) {
		if (frame == null || frame.firstPerson.isEmpty()) return;
		DynamicPlayerPose.Part part = arm == HumanoidArm.RIGHT
				? DynamicPlayerPose.Part.RIGHT_HAND : DynamicPlayerPose.Part.LEFT_HAND;
		float invert = arm == HumanoidArm.RIGHT ? 1 : -1;
		for (Piece piece : frame.firstPerson) {
			if (!piece.pose().touches(part)) continue;
			float[] out = piece.out();
			float weight = out[piece.pose().weightIndex()];
			if (weight <= 0) continue;
			int base = part.ordinal() * DynamicPlayerPose.Compiled.STRIDE;
			float pivotX = invert * 0.56F;
			float pivotY = -0.52F;
			float pivotZ = -0.72F;
			poseStack.translate(pivotX + out[base + 3] * weight / 16F, pivotY + out[base + 4] * weight / 16F,
					pivotZ + out[base + 5] * weight / 16F);
			poseStack.rotate(new Quaternionf().rotationZYX(out[base + 2] * weight, out[base + 1] * weight,
					out[base] * weight));
			poseStack.scale(1 + (out[base + 6] - 1) * weight, 1 + (out[base + 7] - 1) * weight,
					1 + (out[base + 8] - 1) * weight);
			poseStack.translate(-pivotX, -pivotY, -pivotZ);
		}
	}

	public static DynamicPlayerPose.FirstPersonArms arms(Frame frame) {
		return frame == null ? DynamicPlayerPose.FirstPersonArms.VANILLA : frame.arms;
	}

	// ---------------------------------------------------------------- transformations

	private static final class Puppet {
		final String key;
		final Level level;
		final Entity entity;

		Puppet(String key, Level level, Entity entity) {
			this.key = key;
			this.level = level;
			this.entity = entity;
		}
	}

	private static void buildShape(Frame frame, Player player, AvatarRenderState state, ActiveForm active,
			PlayerFormData data, double[] base, float partialTicks) {
		DynamicPlayerShape shape = active.form().shape();
		float visual = state.scale * visualFactor(shape, active.form());
		if (shape.model() != null) {
			var model = shape.model();
			String skin = model.vanillaTexture().hash();
			if (!RuntimeTextureStore.areTexturesReady(model.textureHashes())) return;
			DynamicRigEntityModels.Entry entry = DynamicRigEntityModels.find("player_form:" + active.name(), model);
			DynamicEntityRenderState rig = new DynamicEntityRenderState();
			rig.bodyRot = state.bodyRot;
			rig.yRot = state.yRot;
			rig.xRot = state.xRot;
			rig.scale = visual;
			rig.ageInTicks = state.ageInTicks;
			rig.walkAnimationPos = state.walkAnimationPos;
			rig.walkAnimationSpeed = state.walkAnimationSpeed;
			rig.lightCoords = state.lightCoords;
			rig.outlineColor = state.outlineColor;
			rig.hasRedOverlay = state.hasRedOverlay;
			rig.isInvisible = state.isInvisible;
			rig.nameTag = state.nameTag;
			rig.nameTagAttachment = state.nameTagAttachment;
			rig.isDiscrete = state.isDiscrete;
			System.arraycopy(base, 0, rig.rigSources, 0, DynamicRigSource.COUNT);
			rig.rigSources[DynamicRigSource.RIDDEN.slot()] = player.isVehicle() ? 1 : 0;
			List<String> states = model.rig().states();
			for (int index = 0; index < states.size(); index++) {
				rig.rigSources[DynamicRigSource.COUNT + index] = data.state(active.name(), states.get(index));
			}
			frame.rigShape = new RigShape(entry, rig, skin);
			return;
		}
		String key = shape.entity();
		if (BROKEN_SHAPES.contains(key)) return;
		try {
			Entity puppet = puppet(player, shape);
			if (puppet == null) return;
			sync(puppet, player);
			EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
			@SuppressWarnings("unchecked")
			EntityRenderer<Entity, ?> renderer = (EntityRenderer<Entity, ?>) dispatcher.getRenderer(puppet);
			EntityRenderState puppetState = renderer.createRenderState(puppet, partialTicks);
			if (puppetState instanceof LivingEntityRenderState living) living.scale = visual;
			puppetState.nameTag = state.nameTag;
			puppetState.nameTagAttachment = state.nameTagAttachment;
			puppetState.scoreText = state.scoreText;
			puppetState.isDiscrete = state.isDiscrete;
			puppetState.outlineColor = state.outlineColor;
			frame.shapeState = puppetState;
		} catch (RuntimeException | LinkageError failure) {
			BROKEN_SHAPES.add(key);
			LittleChemistry.LOGGER.warn("Player form shape {} cannot be drawn; showing the player instead", key, failure);
		}
	}

	/** When the form sets its own hitbox height, the body is scaled to fill it. */
	private static float visualFactor(DynamicPlayerShape shape, DynamicPlayerForm form) {
		if (shape.height() <= 0) return 1;
		if (shape.model() != null) return 1;
		float[] size = nativeHeight(shape);
		return size == null || size[0] <= 0 ? 1 : shape.height() / size[0];
	}

	private static float[] nativeHeight(DynamicPlayerShape shape) {
		if (shape.generatedEntity()) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(shape.generatedEntityName());
			return definition == null || definition.entity() == null ? null : new float[] {definition.entity().height()};
		}
		Identifier id = Identifier.tryParse(shape.entity());
		return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id)
				.map(type -> new float[] {type.getDimensions().height()}).orElse(null);
	}

	private static synchronized Entity puppet(Player player, DynamicPlayerShape shape) {
		Level level = player.level();
		String key = shape.entity();
		DynamicContentDefinition generated = null;
		if (shape.generatedEntity()) {
			generated = DynamicContentCatalog.find(shape.generatedEntityName());
			if (generated == null || generated.entity() == null) return null;
			key = key + "@" + System.identityHashCode(generated);
		}
		Puppet puppet = PUPPETS.get(player.getUUID());
		if (puppet != null && puppet.key.equals(key) && puppet.level == level) return puppet.entity;
		Entity entity;
		if (generated != null) {
			EntityType<? extends DynamicCarrierEntity> type = DynamicEntityObjects.carrier(generated.entity().movement(),
					generated.entity().disposition());
			DynamicCarrierEntity carrier = type.create(level, EntitySpawnReason.LOAD);
			if (carrier == null) return null;
			carrier.setDefinition(generated);
			entity = carrier;
		} else {
			Identifier id = Identifier.tryParse(shape.entity());
			EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			entity = type == null ? null : type.create(level, EntitySpawnReason.LOAD);
			if (entity == null) {
				BROKEN_SHAPES.add(shape.entity());
				return null;
			}
		}
		// Renderers key per-entity state (item models, animations) by ID; puppets take IDs no server entity uses.
		entity.setId(nextPuppetId--);
		entity.setSilent(true);
		PUPPETS.put(player.getUUID(), new Puppet(key, level, entity));
		return entity;
	}

	/** Copies the player's motion onto the puppet so the shape's own renderer animates as if it were walking there. */
	private static void sync(Entity puppet, Player player) {
		puppet.setPos(player.getX(), player.getY(), player.getZ());
		puppet.xo = player.xo;
		puppet.yo = player.yo;
		puppet.zo = player.zo;
		puppet.xOld = player.xOld;
		puppet.yOld = player.yOld;
		puppet.zOld = player.zOld;
		puppet.setYRot(player.getYRot());
		puppet.yRotO = player.yRotO;
		puppet.setXRot(player.getXRot());
		puppet.xRotO = player.xRotO;
		puppet.setOnGround(player.onGround());
		puppet.tickCount = player.tickCount;
		puppet.setDeltaMovement(player.getDeltaMovement());
		puppet.setInvisible(player.isInvisible());
		puppet.setShiftKeyDown(player.isShiftKeyDown());
		puppet.setSprinting(player.isSprinting());
		puppet.setRemainingFireTicks(player.getRemainingFireTicks());
		if (puppet instanceof LivingEntity living) {
			living.yBodyRot = player.yBodyRot;
			living.yBodyRotO = player.yBodyRotO;
			living.yHeadRot = player.yHeadRot;
			living.yHeadRotO = player.yHeadRotO;
			living.hurtTime = player.hurtTime;
			living.hurtDuration = player.hurtDuration;
			living.deathTime = player.deathTime;
			WalkAnimationStateAccessor from = (WalkAnimationStateAccessor) player.walkAnimation;
			WalkAnimationStateAccessor to = (WalkAnimationStateAccessor) living.walkAnimation;
			to.littleChemistry$setSpeedOld(from.littleChemistry$getSpeedOld());
			to.littleChemistry$setSpeed(from.littleChemistry$getSpeed());
			to.littleChemistry$setPosition(from.littleChemistry$getPosition());
		}
	}

	/**
	 * Start of {@code EntityRenderDispatcher.submit}: a transformed player draws as its shape, with that renderer's own
	 * offset, shadow and flames. Returns true when it drew the shape instead of the player.
	 */
	public static boolean submitShape(EntityRenderDispatcher dispatcher, AvatarRenderState state, CameraRenderState camera,
			double x, double y, double z, PoseStack poseStack, SubmitNodeCollector nodes) {
		Frame frame = state.getData(FRAME);
		if (frame == null || !frame.hasShape()) return false;
		if (frame.shapeState != null) {
			dispatcher.submit(frame.shapeState, camera, x, y, z, poseStack, nodes);
			return true;
		}
		RigShape shape = frame.rigShape;
		DynamicEntityRenderState rig = shape.state();
		poseStack.pushPose();
		poseStack.translate(x, y, z);
		if (!rig.isInvisible) {
			poseStack.pushPose();
			poseStack.scale(rig.scale, rig.scale, rig.scale);
			poseStack.rotateDegrees(Axis.YP, 180.0F - rig.bodyRot);
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			Identifier texture = RuntimeTextureStore.texture(shape.skinHash());
			nodes.submitModel(shape.entry().model, rig, poseStack, shape.entry().model.renderType(texture), rig.lightCoords,
					LivingEntityRenderer.getOverlayCoords(rig, 0), -1, null, rig.outlineColor);
			poseStack.popPose();
		}
		if (rig.nameTag != null && rig.nameTagAttachment != null) {
			nodes.submitNameTag(poseStack, rig.nameTagAttachment, 0, rig.nameTag, !rig.isDiscrete, rig.lightCoords, camera);
		}
		poseStack.popPose();
		return true;
	}

	// ---------------------------------------------------------------- body add-ons

	/** Per-definition add-on models, built per parent player model (wide and slim arms differ). */
	static final class AddOns {
		final DynamicPlayerForm form;
		final String skinHash;
		final boolean translucent;
		private final Map<PlayerModel, AddOnModel[]> models = new IdentityHashMap<>();

		AddOns(DynamicPlayerForm form) {
			this.form = form;
			this.skinHash = form.addOnSkin().hash();
			this.translucent = DynamicTranslucency.isTranslucent(skinHash);
		}

		synchronized AddOnModel[] models(PlayerModel parent) {
			return models.computeIfAbsent(parent, ignored -> {
				AddOnModel normal = new AddOnModel(this, parent, false);
				AddOnModel glow = form.glowingBones().isEmpty() ? null : new AddOnModel(this, parent, true);
				return new AddOnModel[] {normal, glow};
			});
		}
	}

	/** The rig's bones under six anchor parts that copy the posed player's parts every time it is set up. */
	static final class AddOnModel extends EntityModel<AvatarRenderState> {
		private final AddOns owner;
		private final PlayerModel parent;
		private final DynamicRigParts rig;
		private final boolean glowPass;
		private final boolean[] glowing;
		private final ModelPart head;
		private final ModelPart body;
		private final ModelPart rightArm;
		private final ModelPart leftArm;
		private final ModelPart rightLeg;
		private final ModelPart leftLeg;

		private AddOnModel(AddOns owner, PlayerModel parent, boolean glowPass) {
			this(owner, parent, glowPass, DynamicRigParts.build(owner.form.addOns(), DynamicRigSource.PLAYER,
					owner.form.addOnSkin().texture().width(), owner.form.addOnSkin().texture().height(),
					DynamicPlateExtrusion.Texels.of(owner.form.addOnSkin().texture())));
		}

		private AddOnModel(AddOns owner, PlayerModel parent, boolean glowPass, DynamicRigParts rig) {
			super(root(rig), texture -> owner.translucent ? RenderTypes.entityTranslucent(texture)
					: RenderTypes.entityCutout(texture));
			this.owner = owner;
			this.parent = parent;
			this.rig = rig;
			this.glowPass = glowPass;
			this.glowing = new boolean[rig.parts.length];
			for (int index = 0; index < rig.parts.length; index++) {
				glowing[index] = owner.form.glowingBones().contains(rig.pose.bones().get(index).id());
			}
			ModelPart root = root();
			head = root.getChild("head");
			body = root.getChild("body");
			rightArm = root.getChild("right_arm");
			leftArm = root.getChild("left_arm");
			rightLeg = root.getChild("right_leg");
			leftLeg = root.getChild("left_leg");
		}

		private static ModelPart root(DynamicRigParts rig) {
			Map<String, ModelPart> children = new LinkedHashMap<>();
			for (String anchor : new String[] {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"}) {
				Map<String, ModelPart> bones = rig.topLevel.get(anchor);
				ModelPart part = new ModelPart(List.of(), new LinkedHashMap<>(bones == null ? Map.of() : bones));
				part.setInitialPose(PartPose.ZERO);
				part.resetPose();
				children.put(anchor, part);
			}
			return new ModelPart(List.of(), children);
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			parent.setupAnim(state);
			copy(parent.head, head);
			copy(parent.body, body);
			copy(parent.rightArm, rightArm);
			copy(parent.leftArm, leftArm);
			copy(parent.rightLeg, rightLeg);
			copy(parent.leftLeg, leftLeg);
			Frame frame = state.getData(FRAME);
			if (frame == null) return;
			for (AddOnPiece piece : frame.addOns) {
				if (piece.addOns() != owner) continue;
				rig.apply(piece.sources());
				break;
			}
			if (glowPass) {
				for (int index = 0; index < rig.parts.length; index++) rig.parts[index].skipDraw = !glowing[index];
			}
		}

		private static void copy(ModelPart source, ModelPart target) {
			target.x = source.x;
			target.y = source.y;
			target.z = source.z;
			target.xRot = source.xRot;
			target.yRot = source.yRot;
			target.zRot = source.zRot;
			target.xScale = source.xScale;
			target.yScale = source.yScale;
			target.zScale = source.zScale;
			target.visible = source.visible;
		}
	}

	/** Draws each active form's add-ons on the player, after the body like armor. */
	static final class AddOnLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
		@SuppressWarnings({"unchecked", "rawtypes"})
		AddOnLayer(AvatarRenderer<?> renderer) {
			super((RenderLayerParent) renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector nodes, int lightCoords, AvatarRenderState state,
				float yRot, float xRot) {
			Frame frame = state.getData(FRAME);
			if (frame == null || frame.addOns.isEmpty() || state.isInvisible) return;
			int overlay = LivingEntityRenderer.getOverlayCoords(state, 0);
			for (AddOnPiece piece : frame.addOns) {
				AddOnModel[] models = piece.addOns().models(getParentModel());
				Identifier texture = RuntimeTextureStore.texture(piece.addOns().skinHash);
				RenderType type = models[0].renderType(texture);
				nodes.order(1).submitModel(models[0], state, poseStack, type, lightCoords, overlay, -1, null,
						state.outlineColor);
				if (models[1] != null) {
					nodes.order(2).submitModel(models[1], state, poseStack, type, FULL_BRIGHT, overlay, -1, null,
							state.outlineColor);
				}
			}
		}
	}
}
