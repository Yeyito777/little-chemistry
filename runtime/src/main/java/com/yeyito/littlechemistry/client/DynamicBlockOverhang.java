package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.OctahedralGroup;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockModelBounds;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.SortedSet;

/**
 * Generated blocks whose model reaches into neighbouring cells. Minecraft draws a block entity only while its own
 * section is visible, so a statue's head would vanish whenever the section of its base was culled. Such blocks are
 * drawn from the level's globally rendered set instead, frustum-tested against their whole model, with their own
 * crumbling overlay; every other generated block stays on the cheap per-section path.
 */
public final class DynamicBlockOverhang {
	private static final Quaternionf[] ROTATIONS = new Quaternionf[OctahedralGroup.values().length];

	static {
		for (OctahedralGroup group : OctahedralGroup.values()) {
			ROTATIONS[group.ordinal()] = new Quaternionf().setFromNormalized(new Matrix3f(group.transformation()));
		}
	}

	private DynamicBlockOverhang() {
	}

	/** The renderer's turn for a model orientation (the same rotation the block's shapes take). */
	static Quaternionf rotation(OctahedralGroup orientation) {
		return ROTATIONS[orientation.ordinal()];
	}

	/** Whether {@code blockEntity} draws from the globally rendered set rather than its section. */
	public static boolean offScreen(BlockEntity blockEntity) {
		return blockEntity instanceof DynamicBlockEntity entity && entity.contentId() != null
				&& DynamicBlockModelBounds.overhangs(DynamicContentCatalog.find(entity.contentId()));
	}

	/** Adds an overhanging block to the globally rendered set (once its content is known on the client). */
	public static void track(BlockEntity blockEntity) {
		if (blockEntity.getLevel() instanceof ClientLevel level && offScreen(blockEntity)) {
			level.getGloballyRenderedBlockEntities().add(blockEntity);
		}
	}

	/** Globally drawn blocks are culled here: within render distance and with their model in the view frustum. */
	public static boolean visible(DynamicBlockEntity blockEntity, Vec3 cameraPosition, int viewDistance) {
		if (!offScreen(blockEntity)) return true;
		if (!Vec3.atCenterOf(blockEntity.getBlockPos()).closerThan(cameraPosition, viewDistance + 2)) return false;
		DynamicContentDefinition definition = DynamicContentCatalog.find(blockEntity.contentId());
		AABB bounds = Shapes.rotate(Shapes.create(DynamicBlockModelBounds.bounds(definition)),
				com.yeyito.littlechemistry.content.DynamicCarrierBlock.modelOrientation(definition,
						blockEntity.getBlockState())).bounds().move(blockEntity.getBlockPos());
		var camera = Minecraft.getInstance().gameRenderer.mainCamera();
		return camera == null || camera.getCullFrustum().isVisible(bounds);
	}

	/**
	 * Keeps the globally rendered set current from the section path and gives globally drawn blocks the crumbling
	 * overlay Minecraft passes only to section-drawn ones.
	 */
	static void extract(DynamicBlockEntity blockEntity, DynamicContentDefinition definition,
			DynamicBlockRenderState state, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
		if (definition == null || !DynamicBlockModelBounds.overhangs(definition)
				|| !(blockEntity.getLevel() instanceof ClientLevel level)) {
			return;
		}
		level.getGloballyRenderedBlockEntities().add(blockEntity);
		if (breakProgress != null) return;
		SortedSet<BlockDestructionProgress> progress = level.destructionProgress().get(blockEntity.getBlockPos().asLong());
		if (progress == null || progress.isEmpty()) return;
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		PoseStack pose = new PoseStack();
		pose.translate(blockEntity.getBlockPos().getX() - camera.x, blockEntity.getBlockPos().getY() - camera.y,
				blockEntity.getBlockPos().getZ() - camera.z);
		state.breakProgress = new ModelFeatureRenderer.CrumblingOverlay(progress.last().getProgress(), pose.last());
	}
}
