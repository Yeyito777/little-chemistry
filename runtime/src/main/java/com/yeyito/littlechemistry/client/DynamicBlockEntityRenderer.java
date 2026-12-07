package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockRig;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyRuntime;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlacedShape;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;

public final class DynamicBlockEntityRenderer implements BlockEntityRenderer<DynamicBlockEntity, DynamicBlockRenderState> {
	@Override
	public DynamicBlockRenderState createRenderState() {
		return new DynamicBlockRenderState();
	}

	/**
	 * Generated blocks are whole blocks drawn by this renderer, so they stay as long as the terrain around them: the
	 * game only offers block entities of sections it draws (inside render distance, frustum and cave culling), and the
	 * default 64-block cut-off made them vanish well before the chunk did.
	 */
	@Override
	public boolean shouldRender(DynamicBlockEntity blockEntity, Vec3 cameraPosition) {
		return DynamicBlockOverhang.visible(blockEntity, cameraPosition, getViewDistance());
	}

	@Override
	public int getViewDistance() {
		return net.minecraft.client.Minecraft.getInstance().options.getEffectiveRenderDistance() * 16;
	}

	@Override
	public void extractRenderState(DynamicBlockEntity blockEntity, DynamicBlockRenderState state,
			float partialTick, Vec3 cameraPosition, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
		net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState.extractBase(blockEntity, state, breakProgress);
		Identifier contentId = blockEntity.contentId();
		DynamicContentDefinition definition = DynamicContentCatalog.find(contentId);
		state.textureHash = definition == null ? null : definition.textureHash();
		state.model = definition == null ? null : definition.blockModel();
		boolean assembled = definition != null && definition.block() != null && definition.block().assembly() != null;
		state.assemblyElements = assembled
				? DynamicBlockAssemblyRuntime.selectedElements(definition, blockEntity.assemblyOffset(), blockEntity.getBlockState())
				: null;
		if (definition != null && definition.connections() != null && definition.blockModel() != null && !assembled) {
			state.assemblyElements = com.yeyito.littlechemistry.transport.ConnectionGeometry.elements(
					definition.blockModel().elements(), definition.connections(),
					com.yeyito.littlechemistry.transport.TransportRuntime.localLinks(blockEntity, definition));
		}
		state.tank = TransportTankRenderer.extract(blockEntity, definition);
		state.visualState = blockEntity.visualState();
		state.definition = definition;
		state.plan = BakedBlocks.plan(definition);
		state.glows = RenderFxDraw.intensities(definition, RenderFxDraw.seed(blockEntity.getBlockPos().asLong()),
				name -> blockStateValue(blockEntity, name));
		if (state.visualState == null && assembled) {
			state.visualState = DynamicBlockAssemblyRuntime.selectedVariantId(definition, blockEntity.getBlockState());
		}
		BakedBlocks.BakeStats.rendererCellsThisFrame++;
		var placement = definition == null || definition.item() == null ? null : definition.item().placement();
		state.placedShape = placement == null ? null : placement.shape();
		state.visuallyEmissive = definition != null && definition.block() != null && definition.block().visuallyEmissive()
				|| placement != null && placement.visuallyEmissive();
		state.shape = definition == null || definition.block() == null
				? DynamicBlockShape.FULL_CUBE : definition.block().shape();
		boolean block = definition != null && definition.block() != null;
		state.facing = block ? DynamicCarrierBlock.modelFacing(definition, blockEntity.getBlockState()) : Direction.NORTH;
		state.orientation = block ? DynamicCarrierBlock.modelOrientation(definition, blockEntity.getBlockState())
				: com.mojang.math.OctahedralGroup.IDENTITY;
		DynamicBlockOverhang.extract(blockEntity, definition, state, breakProgress);
		state.fenceNorth = state.shape == DynamicBlockShape.FENCE
				&& blockEntity.getLevel() != null
				&& DynamicCarrierBlock.connectsFence(blockEntity.getLevel(), blockEntity.getBlockPos(),
						DynamicCarrierBlock.orientFromNorth(Direction.NORTH, state.facing));
		state.fenceEast = state.shape == DynamicBlockShape.FENCE
				&& blockEntity.getLevel() != null
				&& DynamicCarrierBlock.connectsFence(blockEntity.getLevel(), blockEntity.getBlockPos(),
						DynamicCarrierBlock.orientFromNorth(Direction.EAST, state.facing));
		state.fenceSouth = state.shape == DynamicBlockShape.FENCE
				&& blockEntity.getLevel() != null
				&& DynamicCarrierBlock.connectsFence(blockEntity.getLevel(), blockEntity.getBlockPos(),
						DynamicCarrierBlock.orientFromNorth(Direction.SOUTH, state.facing));
		state.fenceWest = state.shape == DynamicBlockShape.FENCE
				&& blockEntity.getLevel() != null
				&& DynamicCarrierBlock.connectsFence(blockEntity.getLevel(), blockEntity.getBlockPos(),
						DynamicCarrierBlock.orientFromNorth(Direction.WEST, state.facing));
		state.displays = definition == null || definition.screens() == null ? null
				: com.yeyito.littlechemistry.client.screen.DisplayRendering.block(blockEntity, definition,
						state.facing.toYRot(), cameraPosition);
		state.hiddenSides = state.model == null || blockEntity.getLevel() == null ? 0
				: hiddenSides(blockEntity.getLevel(), blockEntity.getBlockPos(), state.orientation);
		state.mesh = state.model == null ? null : DynamicBlockMeshes.mesh(state.shape, state.model,
				state.assemblyElements, state.fenceNorth, state.fenceEast, state.fenceSouth, state.fenceWest);
		DynamicBlockRig rig = state.model == null ? null : state.model.rig();
		if (rig != null) DynamicBlockRigs.extract(blockEntity, definition.name(), rig, state, partialTick, cameraPosition);
		if (state.visuallyEmissive) {
			Arrays.fill(state.faceLightCoords, LightCoordsUtil.FULL_BRIGHT);
			return;
		}
		if (blockEntity.getLevel() == null) {
			Arrays.fill(state.faceLightCoords, LightCoordsUtil.FULL_BRIGHT);
			return;
		}

		for (Direction direction : Direction.values()) {
			Direction worldDirection = state.orientation.rotate(direction);
			int neighborLight = LightCoordsUtil.getLightCoords(
					blockEntity.getLevel(),
					blockEntity.getBlockPos().relative(worldDirection)
			);
			state.faceLightCoords[direction.ordinal()] = LightCoordsUtil.max(state.lightCoords, neighborLight);
		}
	}

	@Override
	public void submit(DynamicBlockRenderState state, PoseStack poseStack, SubmitNodeCollector nodes,
			CameraRenderState cameraState) {
		com.yeyito.littlechemistry.client.screen.DisplayRendering.submit(state.displays, poseStack, nodes, cameraState);
		if (state.textureHash == null) {
			return;
		}
		boolean rotated = state.orientation != com.mojang.math.OctahedralGroup.IDENTITY;
		if (rotated) poseStack.pushPose();
		try {
			if (rotated) poseStack.rotateAround(DynamicBlockOverhang.rotation(state.orientation), 0.5F, 0.5F, 0.5F);
			// Contents first: a translucent glass model drawn before them would hide them behind its depth.
			int base = 0;
			if (state.tank != null) {
				TransportTankRenderer.submit(state.tank, poseStack, nodes, base++, state.faceLightCoords[Direction.UP.ordinal()]);
			}
			if (state.model == null) {
				Identifier texture = RuntimeTextureStore.texture(state.textureHash);
				nodes.order(base).submitCustomGeometry(
						poseStack,
						DynamicTranslucency.entity(state.textureHash, texture),
						(pose, vertices) -> renderLegacyGeometry(state, pose, vertices)
				);
				RenderFxClient.Glow glow = state.glows == null ? null : RenderFxClient.glow(state.definition, state.textureHash);
				if (glow != null) RenderFxDraw.submit(nodes, base + 1, poseStack, glow, state.glows.get(state.textureHash),
						(pose, vertices) -> renderLegacyGeometry(state, pose, vertices));
				} else {
						int order = base;
						for (String textureId : renderedTextureIds(state)) {
						var texture = textureForState(state.model, textureId, state.visualState);
						// Baked textures are in the chunk mesh; textures under a glow layer stay here with their glow.
						if (state.plan.bakesTexture(texture.hash())) continue;
						nodes.order(order++).submitCustomGeometry(
							poseStack,
							DynamicTranslucency.entity(texture.hash(), RuntimeTextureStore.texture(texture.hash())),
							(pose, vertices) -> renderModelGeometry(state, textureId, pose, vertices)
					);
					Float intensity = state.glows == null ? null : state.glows.get(texture.hash());
					if (intensity != null) {
						RenderFxClient.Glow glow = RenderFxClient.glow(state.definition, texture.hash());
						if (glow != null) RenderFxDraw.submit(nodes, order++, poseStack, glow, intensity,
								(pose, vertices) -> renderModelGeometry(state, textureId, pose, vertices));
					}
				}
			}
			int breakOrder = base + (state.model == null ? 1 : renderedTextureIds(state).size())
					+ (state.glows == null ? 0 : state.glows.size());
			if (state.rig != null) breakOrder = submitRig(state, poseStack, nodes, breakOrder);
			if (state.breakProgress != null) {
				int progress = Math.clamp(state.breakProgress.progress(), 0, ModelBakery.DESTROY_TYPES.size() - 1);
				// The crumbling pass cracks a baked block's chunk model (BakedBlockModel); the textures drawn here
				// (under glow layers) take their crack here, after the glow, which would otherwise cover it.
				List<String> cracked = state.plan.baked() ? crackedTextureIds(state) : null;
				if (cracked == null || !cracked.isEmpty()) nodes.order(breakOrder).submitCustomGeometry(
						poseStack,
						ModelBakery.DESTROY_TYPES.get(progress),
						(pose, vertices) -> {
							VertexConsumer decal = new SheetedDecalTextureGenerator(
									vertices, state.breakProgress.cameraPose(), 1.0F);
							if (state.model == null) renderLegacyGeometry(state, pose, decal);
							else if (cracked == null) renderModelGeometry(state, null, pose, decal);
							else for (String textureId : cracked) renderModelGeometry(state, textureId, pose, decal);
						}
				);
				if (state.rig != null) {
					poseStack.pushPose();
					rigSpace(state, poseStack);
					nodes.order(breakOrder).submitCustomGeometry(poseStack, ModelBakery.DESTROY_TYPES.get(progress),
							(pose, vertices) -> state.rig.draw(pose, new SheetedDecalTextureGenerator(vertices,
									state.breakProgress.cameraPose(), 1.0F), state.rigPose, state.lightCoords,
									OverlayTexture.NO_OVERLAY, false));
					poseStack.popPose();
				}
			}
		} finally {
			if (rotated) poseStack.popPose();
		}
	}

	/** {@code state.<name>} of a placed block for glow layers: numbers, or true/false. */
	private static double blockStateValue(DynamicBlockEntity blockEntity, String name) {
		String value;
		try {
			value = blockEntity.generatedState(name);
		} catch (IllegalArgumentException invalid) {
			return 0;
		}
		if (value == null) return 0;
		if (value.equalsIgnoreCase("true")) return 1;
		try {
			double parsed = Double.parseDouble(value);
			return Double.isFinite(parsed) ? parsed : 0;
		} catch (NumberFormatException notNumber) {
			return 0;
		}
	}

	/** Moving parts in their rig space, skin swapped by the visual state like any model texture; returns the next order. */
	private static int submitRig(DynamicBlockRenderState state, PoseStack poseStack, SubmitNodeCollector nodes, int order) {
		DynamicBlockRigs.Model rig = state.rig;
		float[] posed = state.rigPose;
		var skin = textureForState(state.model, rig.rig.skin().id(), state.visualState);
		var type = DynamicTranslucency.entity(skin.hash(), RuntimeTextureStore.texture(skin.hash()));
		int light = state.visuallyEmissive ? LightCoordsUtil.FULL_BRIGHT : state.lightCoords;
		for (int value : state.faceLightCoords) light = LightCoordsUtil.max(light, value);
		int drawLight = light;
		poseStack.pushPose();
		rigSpace(state, poseStack);
		nodes.order(order++).submitCustomGeometry(poseStack, type,
				(pose, vertices) -> rig.draw(pose, vertices, posed, drawLight, OverlayTexture.NO_OVERLAY, false));
		if (rig.glows()) {
			nodes.order(order++).submitCustomGeometry(poseStack, type,
					(pose, vertices) -> rig.draw(pose, vertices, posed, drawLight, OverlayTexture.NO_OVERLAY, true));
		}
		Float intensity = state.glows == null ? null : state.glows.get(skin.hash());
		RenderFxClient.Glow glow = intensity == null ? null : RenderFxClient.glow(state.definition, skin.hash());
		if (glow != null) RenderFxDraw.submit(nodes, order++, poseStack, glow, intensity,
				(pose, vertices) -> rig.draw(pose, vertices, posed, drawLight, OverlayTexture.NO_OVERLAY, false));
		poseStack.popPose();
		return order;
	}

	/** Cell space (0..1, already turned to the block's facing) to the rig's: element = (8 - x, 16 - y, 8 + z) pixels. */
	static void rigSpace(DynamicBlockRenderState state, PoseStack poseStack) {
		poseStack.translate(0.5F - state.rigOffsetX, 1.0F - state.rigOffsetY, 0.5F - state.rigOffsetZ);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
	}

	/**
	 * Model-space sides whose world neighbour is a solid opaque block, like vanilla's face culling: a wall of generated
	 * blocks then draws its outer skin instead of every face of every block.
	 */
	static int hiddenSides(net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos position,
			com.mojang.math.OctahedralGroup orientation) {
		int hidden = 0;
		for (Direction direction : Direction.values()) {
			net.minecraft.core.BlockPos neighbor = position.relative(orientation.rotate(direction));
			net.minecraft.world.level.block.state.BlockState state = level.getBlockState(neighbor);
			if (state.isSolidRender() || state.getBlock() instanceof DynamicCarrierBlock
					&& state.getValue(DynamicCarrierBlock.OPAQUE)) {
				hidden |= 1 << direction.ordinal();
			}
		}
		return hidden;
	}

	/** Texture ids of a baked block that this renderer draws (and so cracks) rather than the chunk mesh. */
	static List<String> crackedTextureIds(DynamicBlockRenderState state) {
		if (state.model == null || state.plan.glowTargets().isEmpty()) return List.of();
		List<String> drawn = new java.util.ArrayList<>();
		for (String textureId : renderedTextureIds(state)) {
			if (!state.plan.bakesTexture(textureForState(state.model, textureId, state.visualState).hash())) {
				drawn.add(textureId);
			}
		}
		return drawn;
	}

	static java.util.List<String> renderedTextureIds(DynamicBlockRenderState state) {
		return mesh(state).textureIds();
	}

	private static DynamicBlockMeshes.Mesh mesh(DynamicBlockRenderState state) {
		if (state.mesh == null) {
			state.mesh = DynamicBlockMeshes.mesh(state.shape, state.model, state.assemblyElements,
					state.fenceNorth, state.fenceEast, state.fenceSouth, state.fenceWest);
		}
		return state.mesh;
	}

	static com.yeyito.littlechemistry.content.DynamicBlockTexture textureForState(
			com.yeyito.littlechemistry.content.DynamicBlockModel model, String baseId, String visualState) {
		var variant = visualState == null ? null : model.findTexture(baseId + "_" + visualState);
		return variant == null ? model.texture(baseId) : variant;
	}

	private static void renderLegacyGeometry(DynamicBlockRenderState state, PoseStack.Pose pose, VertexConsumer vertices) {
		if (state.placedShape == DynamicPlacedShape.CROSS) {
			DynamicGeometry.cross(pose, vertices, state.faceLightCoords, OverlayTexture.NO_OVERLAY);
		} else if (state.placedShape == DynamicPlacedShape.TORCH) {
			DynamicGeometry.torch(pose, vertices, state.faceLightCoords, OverlayTexture.NO_OVERLAY);
		} else switch (state.shape) {
			case SLAB -> DynamicGeometry.slab(pose, vertices, state.faceLightCoords, OverlayTexture.NO_OVERLAY);
			case STAR -> DynamicGeometry.star(pose, vertices, state.faceLightCoords, OverlayTexture.NO_OVERLAY);
			case FENCE -> DynamicGeometry.fence(pose, vertices, state.faceLightCoords,
					OverlayTexture.NO_OVERLAY, state.fenceNorth, state.fenceEast,
					state.fenceSouth, state.fenceWest);
			default -> DynamicGeometry.cube(pose, vertices, state.faceLightCoords, OverlayTexture.NO_OVERLAY);
		}
	}

	private static void renderModelGeometry(DynamicBlockRenderState state, String textureFilter,
			PoseStack.Pose pose, VertexConsumer vertices) {
		if (!DynamicBlockRigs.PROFILE) {
			drawModelGeometry(state, textureFilter, pose, vertices);
			return;
		}
		long started = System.nanoTime();
		drawModelGeometry(state, textureFilter, pose, vertices);
		DynamicBlockRigs.profileStatic(System.nanoTime() - started);
	}

	private static void drawModelGeometry(DynamicBlockRenderState state, String textureFilter,
			PoseStack.Pose pose, VertexConsumer vertices) {
		DynamicBlockMeshes.draw(mesh(state), textureFilter, pose, vertices, state.faceLightCoords, OverlayTexture.NO_OVERLAY,
				state.hiddenSides);
	}
}
