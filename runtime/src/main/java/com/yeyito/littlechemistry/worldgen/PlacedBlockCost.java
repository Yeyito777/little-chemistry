package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelBounds;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.transport.DynamicTransportSpec;
import org.jspecify.annotations.Nullable;

/**
 * What a generated block that is not a natural form costs when worldgen places many of them. Static ones (a custom
 * model without a rig, glow layers, a visible tank, or parts reaching past the cell) are baked into chunk section
 * meshes like vanilla blocks: no per-frame cost, a one-off meshing cost and mesh memory that grow with the model's
 * element count. The rest are drawn by the block-entity renderer every frame, and a {@code blockTick} behavior runs
 * for every placed block every tick, so those stay rare.
 *
 * <p>Measured Dec 5 (polish lane, live-world copy, a 6-element static ground cover patched at 3 x 8 per chunk,
 * ~14 placed per surface chunk): natural generation 122 vs ~15-40 us per chunk (~7 us per placed block entity); server
 * tick 7.3 vs 7.1 ms with ~3,600 of them loaded; client section meshing 19.8 ms (11.5 ms CPU) vs 7.1 ms (3.8 ms CPU)
 * for sections holding ~10 of them, ~0.7 ms CPU and ~12 KB of mesh per block (105 quads: cut-out pixels and rotated
 * faces mesh to far more quads than elements). Frame time was unchanged (baked). The budget keeps a chunk's extra
 * meshing to about one vanilla section compile.</p>
 */
public final class PlacedBlockCost {
	/** Patch blocks per chunk for blocks drawn every frame or ticking every tick (the old limit for every shape). */
	public static final float MAX_PER_FRAME_BLOCKS_PER_CHUNK = 3;
	/** Patch blocks per chunk for static, chunk-meshed blocks of the smallest models. */
	public static final float MAX_BAKED_BLOCKS_PER_CHUNK = 12;
	/** Model elements per chunk that patches of static blocks may add (blocks per chunk x elements). */
	public static final int MAX_BAKED_ELEMENTS_PER_CHUNK = 48;
	/** Generated blocks drawn per frame one structure may place. */
	public static final int MAX_PER_FRAME_STRUCTURE_BLOCKS = 64;
	/** Generated (non-natural) blocks of any kind one structure may place. */
	public static final int MAX_STRUCTURE_BLOCKS = 256;

	private PlacedBlockCost() {
	}

	/** Why a block is drawn every frame or ticks, or null when it is baked and idle. */
	public static @Nullable String expensive(@Nullable DynamicBlockProperties block, @Nullable DynamicBlockModel model,
			@Nullable DynamicRenderFx renderFx, @Nullable DynamicTransportSpec transport, @Nullable String behaviorSource) {
		if (block == null) return null;
		if (block.assembly() != null) return "it is a multi-block assembly";
		if (model == null) return "it has no custom model";
		if (model.rig() != null) return "its model has a moving rig";
		if (renderFx != null && !renderFx.glows().isEmpty()) return "it has glow layers";
		if (transport != null && transport.tank() != null && transport.tank().showContents()) {
			return "it shows its tank contents";
		}
		if (DynamicBlockModelBounds.overhangs(model.elements())) return "its model reaches outside its cell";
		if (behaviorSource != null && DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.BLOCK_TICK)) {
			return "its blockTick behavior runs every tick for every placed block";
		}
		return null;
	}

	public static @Nullable String expensive(GeneratedContentSpec spec) {
		return expensive(spec.block(), spec.blockModel(), spec.renderFx(), spec.transport(), spec.behaviorSource());
	}

	public static @Nullable String expensive(DynamicContentDefinition definition) {
		return expensive(definition.block(), definition.blockModel(), definition.renderFx(), definition.transport(),
				definition.behaviorSource());
	}

	/** Model elements a placed block meshes (at least 1). */
	public static int elements(@Nullable DynamicBlockModel model) {
		return model == null ? 1 : Math.max(1, model.elements().size());
	}

	/** Patch blocks per chunk allowed for this block; never below the old flat limit of 3. */
	public static float maxPatchBlocksPerChunk(@Nullable String expensive, int elements) {
		if (expensive != null) return MAX_PER_FRAME_BLOCKS_PER_CHUNK;
		float byElements = (float) MAX_BAKED_ELEMENTS_PER_CHUNK / Math.max(1, elements);
		return Math.max(MAX_PER_FRAME_BLOCKS_PER_CHUNK, Math.min(MAX_BAKED_BLOCKS_PER_CHUNK, byElements));
	}
}
