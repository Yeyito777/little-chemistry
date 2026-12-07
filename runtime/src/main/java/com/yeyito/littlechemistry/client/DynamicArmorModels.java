package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicArmorAnchor;
import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicArmorGeometry;
import com.yeyito.littlechemistry.content.DynamicArmorGeometryPart;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicBoxShaping;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.mixin.ModelPartAccessor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;


import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Builds bounded AI-authored armor cuboids or rigs on Minecraft's normally animated humanoid anchors. */
public final class DynamicArmorModels {
	private static final Map<HumanoidModel<?>, Map<Key, HumanoidModel<HumanoidRenderState>>> CACHE =
			new IdentityHashMap<>();

	/** The sheet's pixels shape thin plates, so a model is cached per geometry and sheet. */
	private record Key(DynamicArmorGeometry geometry, String sheetHash) {
	}

	private DynamicArmorModels() {
	}

	/**
	 * Minecraft's own armor model per selected model and sheet hash, rebuilt with {@link DynamicBoxShaping} applied to
	 * its boxes; empty when the sheet changes nothing, so ordinary armor keeps the vanilla model untouched.
	 */
	private static final Map<HumanoidModel<?>, Map<String, Optional<HumanoidModel<HumanoidRenderState>>>> VANILLA_SHAPED =
			new IdentityHashMap<>();

	/** True when the item replaces Minecraft's armor model with its own authored geometry. */
	public static boolean hasAuthoredGeometry(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition != null && definition.armorGeometry() != null;
	}

	/**
	 * The model to draw instead of {@code selectedModel}: the item's authored geometry, or Minecraft's armor model
	 * shaped against the item's sheet when that hides or moves any face; null to draw {@code selectedModel} itself.
	 */
	public static synchronized HumanoidModel<HumanoidRenderState> find(ItemStack stack, HumanoidModel<?> selectedModel) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null) return null;
		DynamicArmorGeometry geometry = definition.armorGeometry();
		DynamicArmorDisplayTextureSpec.State active = activeSheet(definition, stack);
		DynamicArmorDisplayTextureSpec sheet = active != null ? active.sheet() : definition.armorDisplayTexture();
		String sheetHash = active != null ? active.hash() : definition.armorDisplayTextureHash();
		if (geometry == null) {
			if (sheet == null || sheetHash == null) return null;
			return VANILLA_SHAPED.computeIfAbsent(selectedModel, ignored -> new HashMap<>())
					.computeIfAbsent(sheetHash, ignored -> Optional.ofNullable(
							shapeVanilla(selectedModel, new DynamicPlateExtrusion.Texels(DynamicArmorDisplayTextureSpec.WIDTH,
									DynamicArmorDisplayTextureSpec.HEIGHT, sheet.argb()))))
					.orElse(null);
		}
		DynamicArmorSlot slot = definition.armor() == null ? null : definition.armor().slot();
		return CACHE.computeIfAbsent(selectedModel, ignored -> new HashMap<>())
				.computeIfAbsent(new Key(geometry, sheetHash),
						ignored -> build(geometry, sheetTexels(sheet, geometry), selectedModel, slot));
	}

	/** The pixels the geometry samples: its own skin, else the worn 64x32 sheet. */
	private static DynamicPlateExtrusion.Texels sheetTexels(DynamicArmorDisplayTextureSpec sheet, DynamicArmorGeometry geometry) {
		if (geometry.skin() != null) return DynamicPlateExtrusion.Texels.of(geometry.skin().texture());
		if (sheet == null) return null;
		return new DynamicPlateExtrusion.Texels(DynamicArmorDisplayTextureSpec.WIDTH, DynamicArmorDisplayTextureSpec.HEIGHT,
				sheet.argb());
	}

	/** The alternate sheet the stack's held state selects, or null for the definition's own sheet. */
	public static DynamicArmorDisplayTextureSpec.State activeSheet(ItemStack stack) {
		return activeSheet(DynamicContentObjects.definition(stack), stack);
	}

	private static DynamicArmorDisplayTextureSpec.State activeSheet(DynamicContentDefinition definition, ItemStack stack) {
		if (definition == null || definition.armorDisplayTexture() == null
				|| definition.armorDisplayTexture().states().isEmpty()) return null;
		return definition.armorDisplayTexture().active(stack.get(DynamicContentObjects.HELD_STATE));
	}

	static HumanoidModel<HumanoidRenderState> build(DynamicArmorGeometry geometry, DynamicPlateExtrusion.Texels sheet,
			HumanoidModel<?> selectedModel) {
		return build(geometry, sheet, selectedModel, null);
	}

	/** {@code slot} names which worn stack's held state a rig's {@code state.<name>} channels read. */
	static HumanoidModel<HumanoidRenderState> build(DynamicArmorGeometry geometry, DynamicPlateExtrusion.Texels sheet,
			HumanoidModel<?> selectedModel, DynamicArmorSlot slot) {
		if (geometry.rig() != null) return buildRig(geometry, sheet, selectedModel, slot);
		// Parts are built here rather than through CubeListBuilder so a thin cut-out part can be an extruded plate.
		EnumMap<DynamicArmorAnchor, Map<String, ModelPart>> parts = new EnumMap<>(DynamicArmorAnchor.class);
		for (DynamicArmorGeometryPart part : geometry.parts()) {
			ModelPart.Cube vanilla = new ModelPart.Cube(part.textureU(), part.textureV(), part.x(), part.y(), part.z(),
					part.width(), part.height(), part.depth(), part.dilation(), part.dilation(), part.dilation(),
					part.mirror(), 64, 32, EnumSet.allOf(Direction.class));
			ModelPart.Cube cube = DynamicPlateCube.shape(vanilla, 64, 32, sheet);
			ModelPart child = new ModelPart(List.of(cube), Map.of());
			child.setInitialPose(PartPose.offsetAndRotation(part.pivotX(), part.pivotY(), part.pivotZ(),
					(float) Math.toRadians(part.pitch()), (float) Math.toRadians(part.yaw()),
					(float) Math.toRadians(part.roll())));
			child.resetPose();
			parts.computeIfAbsent(part.anchor(), ignored -> new LinkedHashMap<>()).put("little_chemistry_" + part.id(), child);
		}
		Map<String, ModelPart> headChildren = new LinkedHashMap<>(parts.getOrDefault(DynamicArmorAnchor.HEAD, Map.of()));
		headChildren.put("hat", anchor(Map.of(), PartPose.ZERO));
		Map<String, ModelPart> rootChildren = new LinkedHashMap<>();
		rootChildren.put("head", anchor(headChildren, PartPose.ZERO));
		rootChildren.put("body", anchor(parts.getOrDefault(DynamicArmorAnchor.BODY, Map.of()), PartPose.ZERO));
		rootChildren.put("right_arm", anchor(parts.getOrDefault(DynamicArmorAnchor.RIGHT_ARM, Map.of()), PartPose.offset(-5, 2, 0)));
		rootChildren.put("left_arm", anchor(parts.getOrDefault(DynamicArmorAnchor.LEFT_ARM, Map.of()), PartPose.offset(5, 2, 0)));
		rootChildren.put("right_leg", anchor(parts.getOrDefault(DynamicArmorAnchor.RIGHT_LEG, Map.of()),
				PartPose.offset(-1.9F, 12, 0)));
		rootChildren.put("left_leg", anchor(parts.getOrDefault(DynamicArmorAnchor.LEFT_LEG, Map.of()),
				PartPose.offset(1.9F, 12, 0)));
		return new AnchoredArmorModel(new ModelPart(List.of(), rootChildren), selectedModel, null, null, List.of());
	}

	/** {@code selectedModel} rebuilt with every box shaped against {@code sheet}, or null when no box changes. */
	static HumanoidModel<HumanoidRenderState> shapeVanilla(HumanoidModel<?> selectedModel, DynamicPlateExtrusion.Texels sheet) {
		boolean[] changed = {false};
		ModelPart root = copyShaped(selectedModel.root(), sheet, changed);
		return changed[0] ? new AnchoredArmorModel(root, selectedModel, null, null, List.of()) : null;
	}

	private static ModelPart copyShaped(ModelPart part, DynamicPlateExtrusion.Texels sheet, boolean[] changed) {
		ModelPartAccessor access = (ModelPartAccessor) (Object) part;
		List<ModelPart.Cube> cubes = new ArrayList<>(access.littleChemistry$cubes().size());
		for (ModelPart.Cube cube : access.littleChemistry$cubes()) {
			ModelPart.Cube shaped = DynamicPlateCube.shape(cube, DynamicArmorDisplayTextureSpec.WIDTH,
					DynamicArmorDisplayTextureSpec.HEIGHT, sheet);
			if (shaped != cube) changed[0] = true;
			cubes.add(shaped);
		}
		Map<String, ModelPart> children = new LinkedHashMap<>();
		for (var entry : access.littleChemistry$children().entrySet()) {
			children.put(entry.getKey(), copyShaped(entry.getValue(), sheet, changed));
		}
		ModelPart copy = new ModelPart(cubes, children);
		copy.setInitialPose(part.getInitialPose());
		copy.loadPose(part.storePose());
		copy.visible = part.visible;
		copy.skipDraw = part.skipDraw;
		return copy;
	}

	/** Format 2: rig bones become children of the anchor parts, which then copy the wearer's pose every frame. */
	private static HumanoidModel<HumanoidRenderState> buildRig(DynamicArmorGeometry geometry,
			DynamicPlateExtrusion.Texels sheet, HumanoidModel<?> selectedModel, DynamicArmorSlot slot) {
		DynamicRigParts rig = DynamicRigParts.build(geometry.rig(), DynamicRigSource.ARMOR,
				geometry.textureWidth(), geometry.textureHeight(), sheet);
		Map<String, ModelPart> rootChildren = new LinkedHashMap<>();
		Map<String, ModelPart> headChildren = new LinkedHashMap<>(anchorChildren(rig, DynamicArmorAnchor.HEAD));
		headChildren.put("hat", anchor(Map.of(), PartPose.ZERO));
		rootChildren.put("head", anchor(headChildren, PartPose.ZERO));
		rootChildren.put("body", anchor(anchorChildren(rig, DynamicArmorAnchor.BODY), PartPose.ZERO));
		rootChildren.put("right_arm", anchor(anchorChildren(rig, DynamicArmorAnchor.RIGHT_ARM), PartPose.offset(-5, 2, 0)));
		rootChildren.put("left_arm", anchor(anchorChildren(rig, DynamicArmorAnchor.LEFT_ARM), PartPose.offset(5, 2, 0)));
		rootChildren.put("right_leg", anchor(anchorChildren(rig, DynamicArmorAnchor.RIGHT_LEG), PartPose.offset(-1.9F, 12, 0)));
		rootChildren.put("left_leg", anchor(anchorChildren(rig, DynamicArmorAnchor.LEFT_LEG), PartPose.offset(1.9F, 12, 0)));
		return new AnchoredArmorModel(new ModelPart(List.of(), rootChildren), selectedModel, rig,
				geometry.rig().states().isEmpty() ? null : slot, geometry.rig().states());
	}

	private static Map<String, ModelPart> anchorChildren(DynamicRigParts rig, DynamicArmorAnchor anchor) {
		Map<String, ModelPart> children = rig.topLevel.get(anchor.serializedName());
		return children == null ? Map.of() : children;
	}

	private static ModelPart anchor(Map<String, ModelPart> children, PartPose pose) {
		ModelPart part = new ModelPart(List.of(), new LinkedHashMap<>(children));
		part.setInitialPose(pose);
		part.resetPose();
		return part;
	}

	public static synchronized void clear() {
		CACHE.clear();
		VANILLA_SHAPED.clear();
	}

	/** The item's worn 64x32 sheet hash, or null for anything that is not generated armor. */
	public static String sheetHash(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition == null || definition.armor() == null ? null : definition.effectiveArmorDisplayTextureHash();
	}

	/** True when the item's authored rig samples its own skin rather than the 64x32 equipped sheet. */
	public static String skinHash(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicArmorGeometry geometry = definition == null ? null : definition.armorGeometry();
		return geometry == null || geometry.skin() == null ? null : geometry.skin().hash();
	}

	/** Writes the stack's {@code state.<name>} values after the fixed sources; unset states read 0. */
	static void fillStates(double[] sources, List<String> states, ItemStack stack) {
		var held = stack == null ? null : stack.get(DynamicContentObjects.HELD_STATE);
		for (int index = 0; index < states.size(); index++) {
			Float value = held == null ? null : held.values().get(states.get(index));
			sources[DynamicRigSource.COUNT + index] = value == null ? 0 : value;
		}
	}

	private static final class AnchoredArmorModel extends HumanoidModel<HumanoidRenderState> {
		private final HumanoidModel<HumanoidRenderState> selectedModel;
		private final DynamicRigParts rig;
		private final double[] sources;
		/** The slot whose worn stack carries the rig's declared states; null when the rig declares none. */
		private final DynamicArmorSlot stateSlot;
		private final List<String> states;

		@SuppressWarnings("unchecked")
		private AnchoredArmorModel(ModelPart root, HumanoidModel<?> selectedModel, DynamicRigParts rig,
				DynamicArmorSlot stateSlot, List<String> states) {
			super(root);
			this.selectedModel = (HumanoidModel<HumanoidRenderState>) selectedModel;
			this.rig = rig;
			this.sources = rig == null ? null : rig.pose.newSources();
			this.stateSlot = rig == null ? null : stateSlot;
			this.states = this.stateSlot == null ? List.of() : List.copyOf(states);
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			selectedModel.setupAnim(state);
			copyPose(selectedModel.root(), root());
			copyPose(selectedModel.head, head);
			copyPose(selectedModel.hat, hat);
			copyPose(selectedModel.body, body);
			copyPose(selectedModel.rightArm, rightArm);
			copyPose(selectedModel.leftArm, leftArm);
			copyPose(selectedModel.rightLeg, rightLeg);
			copyPose(selectedModel.leftLeg, leftLeg);
			if (rig == null) return;
			sources[DynamicRigSource.TIME.slot()] = state.ageInTicks / 20.0;
			sources[DynamicRigSource.WALK.slot()] = state.walkAnimationPos;
			sources[DynamicRigSource.WALK_AMOUNT.slot()] = state.walkAnimationSpeed;
			sources[DynamicRigSource.IDLE.slot()] = 1.0 - Math.min(1.0F, state.walkAnimationSpeed);
			sources[DynamicRigSource.IN_WATER.slot()] = state.isInWater ? 1 : 0;
			sources[DynamicRigSource.ATTACK.slot()] = state.swingAnimation;
			sources[DynamicRigSource.HURT.slot()] = state.hasRedOverlay ? 1 : 0;
			sources[DynamicRigSource.HEAD_YAW.slot()] = state.yRot;
			sources[DynamicRigSource.HEAD_PITCH.slot()] = state.xRot;
			sources[DynamicRigSource.SNEAKING.slot()] = state.isCrouching ? 1 : 0;
			sources[DynamicRigSource.GLIDING.slot()] = state.isFallFlying ? 1 : 0;
			if (stateSlot != null) fillStates(sources, states, worn(state, stateSlot));
			rig.apply(sources);
		}

		/**
		 * Submissions are drawn later from the wearer's render state, which holds a copy of each worn stack, so the
		 * states read here are the ones of the stack this model was submitted for.
		 */
		private static ItemStack worn(HumanoidRenderState state, DynamicArmorSlot slot) {
			return switch (slot) {
				case HEAD -> state.headEquipment;
				case CHEST -> state.chestEquipment;
				case LEGGINGS -> state.legsEquipment;
				case BOOTS -> state.feetEquipment;
			};
		}

		private static void copyPose(ModelPart source, ModelPart target) {
			target.x = source.x; target.y = source.y; target.z = source.z;
			target.xRot = source.xRot; target.yRot = source.yRot; target.zRot = source.zRot;
			target.xScale = source.xScale; target.yScale = source.yScale; target.zScale = source.zScale;
			target.visible = source.visible; target.skipDraw = source.skipDraw;
		}
	}
}
