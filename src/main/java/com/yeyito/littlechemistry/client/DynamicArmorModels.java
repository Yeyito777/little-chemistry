package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicArmorAnchor;
import com.yeyito.littlechemistry.content.DynamicArmorGeometry;
import com.yeyito.littlechemistry.content.DynamicArmorGeometryPart;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds bounded AI-authored armor cuboids or rigs on Minecraft's normally animated humanoid anchors. */
public final class DynamicArmorModels {
	private static final Map<HumanoidModel<?>, Map<DynamicArmorGeometry, HumanoidModel<HumanoidRenderState>>> CACHE =
			new IdentityHashMap<>();

	private DynamicArmorModels() {
	}

	public static synchronized HumanoidModel<HumanoidRenderState> find(ItemStack stack, HumanoidModel<?> selectedModel) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicArmorGeometry geometry = definition == null ? null : definition.armorGeometry();
		if (geometry == null) return null;
		return CACHE.computeIfAbsent(selectedModel, ignored -> new HashMap<>())
				.computeIfAbsent(geometry, ignored -> build(geometry, selectedModel));
	}

	static HumanoidModel<HumanoidRenderState> build(DynamicArmorGeometry geometry, HumanoidModel<?> selectedModel) {
		if (geometry.rig() != null) return buildRig(geometry, selectedModel);
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		EnumMap<DynamicArmorAnchor, PartDefinition> anchors = new EnumMap<>(DynamicArmorAnchor.class);
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		anchors.put(DynamicArmorAnchor.HEAD, head);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		anchors.put(DynamicArmorAnchor.BODY, root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO));
		anchors.put(DynamicArmorAnchor.RIGHT_ARM, root.addOrReplaceChild(
				"right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F)));
		anchors.put(DynamicArmorAnchor.LEFT_ARM, root.addOrReplaceChild(
				"left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F)));
		anchors.put(DynamicArmorAnchor.RIGHT_LEG, root.addOrReplaceChild(
				"right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F)));
		anchors.put(DynamicArmorAnchor.LEFT_LEG, root.addOrReplaceChild(
				"left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F)));

		for (DynamicArmorGeometryPart part : geometry.parts()) {
			CubeListBuilder cube = CubeListBuilder.create().texOffs(part.textureU(), part.textureV())
					.mirror(part.mirror())
					.addBox(part.x(), part.y(), part.z(), part.width(), part.height(), part.depth(),
							new CubeDeformation(part.dilation()));
			anchors.get(part.anchor()).addOrReplaceChild("little_chemistry_" + part.id(), cube,
					PartPose.offsetAndRotation(part.pivotX(), part.pivotY(), part.pivotZ(),
							(float) Math.toRadians(part.pitch()), (float) Math.toRadians(part.yaw()),
							(float) Math.toRadians(part.roll())));
		}
		return new AnchoredArmorModel(LayerDefinition.create(mesh, 64, 32).bakeRoot(), selectedModel, null);
	}

	/** Format 2: rig bones become children of the anchor parts, which then copy the wearer's pose every frame. */
	private static HumanoidModel<HumanoidRenderState> buildRig(DynamicArmorGeometry geometry, HumanoidModel<?> selectedModel) {
		DynamicRigParts rig = DynamicRigParts.build(geometry.rig(), DynamicRigSource.ARMOR,
				geometry.textureWidth(), geometry.textureHeight());
		Map<String, ModelPart> rootChildren = new LinkedHashMap<>();
		Map<String, ModelPart> headChildren = new LinkedHashMap<>(anchorChildren(rig, DynamicArmorAnchor.HEAD));
		headChildren.put("hat", anchor(Map.of(), PartPose.ZERO));
		rootChildren.put("head", anchor(headChildren, PartPose.ZERO));
		rootChildren.put("body", anchor(anchorChildren(rig, DynamicArmorAnchor.BODY), PartPose.ZERO));
		rootChildren.put("right_arm", anchor(anchorChildren(rig, DynamicArmorAnchor.RIGHT_ARM), PartPose.offset(-5, 2, 0)));
		rootChildren.put("left_arm", anchor(anchorChildren(rig, DynamicArmorAnchor.LEFT_ARM), PartPose.offset(5, 2, 0)));
		rootChildren.put("right_leg", anchor(anchorChildren(rig, DynamicArmorAnchor.RIGHT_LEG), PartPose.offset(-1.9F, 12, 0)));
		rootChildren.put("left_leg", anchor(anchorChildren(rig, DynamicArmorAnchor.LEFT_LEG), PartPose.offset(1.9F, 12, 0)));
		return new AnchoredArmorModel(new ModelPart(List.of(), rootChildren), selectedModel, rig);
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
	}

	/** True when the item's authored rig samples its own skin rather than the 64x32 equipped sheet. */
	public static String skinHash(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		DynamicArmorGeometry geometry = definition == null ? null : definition.armorGeometry();
		return geometry == null || geometry.skin() == null ? null : geometry.skin().hash();
	}

	private static final class AnchoredArmorModel extends HumanoidModel<HumanoidRenderState> {
		private final HumanoidModel<HumanoidRenderState> selectedModel;
		private final DynamicRigParts rig;
		private final double[] sources;

		@SuppressWarnings("unchecked")
		private AnchoredArmorModel(ModelPart root, HumanoidModel<?> selectedModel, DynamicRigParts rig) {
			super(root);
			this.selectedModel = (HumanoidModel<HumanoidRenderState>) selectedModel;
			this.rig = rig;
			this.sources = rig == null ? null : rig.pose.newSources();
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
			rig.apply(sources);
		}

		private static void copyPose(ModelPart source, ModelPart target) {
			target.x = source.x; target.y = source.y; target.z = source.z;
			target.xRot = source.xRot; target.yRot = source.yRot; target.zRot = source.zRot;
			target.xScale = source.xScale; target.yScale = source.yScale; target.zScale = source.zScale;
			target.visible = source.visible; target.skipDraw = source.skipDraw;
		}
	}
}
