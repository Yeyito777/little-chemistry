package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockOcclusion;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import com.mojang.math.OctahedralGroup;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3fc;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The carrier block's chunk model: emits a placed generated block's static geometry from its block entity's render
 * data while the section meshes (see {@link BakedBlocks}). Vertices come from the same cached mesh the block-entity
 * renderer replays ({@link DynamicBlockMeshes}), turned to the block's facing and mapped into its textures' atlas
 * slots ({@link BakedBlockAtlas}); the renderer then lights, shades and ambient-occludes them like vanilla quads.
 *
 * A quad lying on the block's side is left out when the neighbour hides that side (a solid or opaque block, or a
 * generated neighbour whose opaque faces cover the quad), as vanilla culls faces.
 *
 * The same quads give a block being mined its crack overlay: Minecraft's crumbling pass draws the block's model with
 * the destroy-stage texture projected over it, but asks for the quads without a level (see {@link #crackingLevel}).
 * Whatever the block-entity renderer draws (glow-covered textures, rigs, unbaked blocks) takes its crack there.
 */
final class BakedBlockModel extends WrapperBlockStateModel {
	BakedBlockModel(BlockStateModel wrapped) {
		super(wrapped);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
			RandomSource random, Predicate<@Nullable Direction> cullTest) {
		if (!BakedBlocks.enabled() || !BakedBlockAtlas.ready()) return;
		boolean crack = false;
		DynamicBlockEntity.RenderData data = level.getBlockEntityRenderData(pos) instanceof DynamicBlockEntity.RenderData
				found ? found : null;
		if (data == null) {
			// The crumbling pass asks for the block's quads without a level; the crack overlay needs the very same
			// geometry, so read the placed block from the client level instead.
			ClientLevel client = crackingLevel(level, pos, state);
			if (client == null || !(client.getBlockEntityRenderData(pos) instanceof DynamicBlockEntity.RenderData live)) {
				return;
			}
			data = live;
			level = client;
			crack = true;
		}
		DynamicContentDefinition definition = DynamicContentCatalog.find(data.contentId());
		BakedBlocks.Plan plan = BakedBlocks.plan(definition);
		if (!plan.baked()) return;
		BakedBlocks.Look look = BakedBlocks.look(definition, data, state, level, pos);
		if (look == null) return;
		int quads = emit((positions, uvs, layer, emissive, axisAligned, side) -> {
			for (int corner = 0; corner < 4; corner++) {
				emitter.pos(corner, positions[corner * 3], positions[corner * 3 + 1], positions[corner * 3 + 2]);
				emitter.uv(corner, uvs[corner * 2], uvs[corner * 2 + 1]);
				emitter.color(corner, -1);
			}
			emitter.chunkLayer(layer);
			emitter.emissive(emissive);
			// Full-bright like the block-entity renderer drew it: no ambient-occlusion darkening either.
			emitter.ambientOcclusion(emissive ? TriState.FALSE : TriState.DEFAULT);
			emitter.shadeMode(axisAligned ? ShadeMode.VANILLA : ShadeMode.ENHANCED);
			emitter.cullFace(null);
			emitter.nominalFace(side);
			emitter.emit();
		}, look, plan, level, pos, state);
		if (crack) return;
		BakedBlocks.BakeStats.quadsEmitted(quads);
		BakedBlocks.BakeStats.BLOCKS_EMITTED.incrementAndGet();
	}

	/** One finished quad: block-space corners (x, y, z each), atlas UVs (u, v each), and how it draws. */
	@FunctionalInterface
	interface QuadSink {
		void quad(float[] positions, float[] uvs, ChunkSectionLayer layer, boolean emissive, boolean axisAligned,
				@Nullable Direction side);
	}

	/**
	 * The client level when Minecraft's crumbling pass asks for {@code state} at {@code pos}: it passes an empty
	 * level, and only a block being broken right now is drawn this way. Null for every other caller.
	 */
	private static @Nullable ClientLevel crackingLevel(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		if (level != BlockAndTintGetter.EMPTY) return null;
		ClientLevel client = Minecraft.getInstance().level;
		if (client == null || !client.destructionProgress().containsKey(pos.asLong())) return null;
		return client.getBlockState(pos) == state ? client : null;
	}

	static int emit(QuadSink sink, BakedBlocks.Look look, BakedBlocks.Plan plan, BlockGetter level, BlockPos pos,
			BlockState state) {
		float[] positions = new float[12];
		float[] uvs = new float[8];
		Culling culling = new Culling(level, pos, state);
		int emitted = 0;
		OctahedralGroup orientation = look.orientation();
		float[] turn = TURNS[orientation.ordinal()];
		for (DynamicBlockMeshes.Group group : look.mesh().groups()) {
			DynamicBlockTexture texture = DynamicBlockEntityRenderer.textureForState(look.model(), group.textureId(),
					look.visualState());
			if (!plan.bakesTexture(texture.hash())) continue;
			BakedBlockAtlas.Slot slot = BakedBlockAtlas.slot(look.slotKey(group.textureId(), texture.hash()));
			if (slot == null) continue;
			float[] data = group.vertices();
			for (int quad = 0; quad + DynamicBlockMeshes.STRIDE * 4 <= data.length; quad += DynamicBlockMeshes.STRIDE * 4) {
				for (int corner = 0; corner < 4; corner++) {
					int vertex = quad + corner * DynamicBlockMeshes.STRIDE;
					turn(turn, data[vertex], data[vertex + 1], data[vertex + 2], positions, corner * 3);
					uvs[corner * 2] = BakedBlockAtlas.u(slot, data[vertex + 3]);
					uvs[corner * 2 + 1] = BakedBlockAtlas.v(slot, data[vertex + 4]);
				}
				int cull = (int) data[quad + 9];
				Direction side = cull < 0 ? null : orientation.rotate(Direction.values()[cull]);
				if (side != null && culling.hidden(side, positions)) continue;
				float normalX = data[quad + 5];
				float normalY = data[quad + 6];
				float normalZ = data[quad + 7];
				boolean axisAligned = (normalX == 0 ? 0 : 1) + (normalY == 0 ? 0 : 1) + (normalZ == 0 ? 0 : 1) == 1;
				sink.quad(positions, uvs, slot.layer(), look.emissive(), axisAligned, side);
				emitted++;
			}
		}
		return emitted;
	}

	/** Each orientation's 3x3 matrix, row-major: the same turn the renderer's pose and the block's shapes take. */
	private static final float[][] TURNS = new float[OctahedralGroup.values().length][];

	static {
		for (OctahedralGroup group : OctahedralGroup.values()) {
			Matrix3fc matrix = group.transformation();
			TURNS[group.ordinal()] = new float[] {
					matrix.m00(), matrix.m10(), matrix.m20(),
					matrix.m01(), matrix.m11(), matrix.m21(),
					matrix.m02(), matrix.m12(), matrix.m22()};
		}
	}

	/** Model-space point (0..1 in the cell) turned by {@code orientation} about the cell's centre. */
	static void turn(OctahedralGroup orientation, float x, float y, float z, float[] out, int offset) {
		turn(TURNS[orientation.ordinal()], x, y, z, out, offset);
	}

	private static void turn(float[] m, float x, float y, float z, float[] out, int offset) {
		float dx = x - 0.5F;
		float dy = y - 0.5F;
		float dz = z - 0.5F;
		out[offset] = m[0] * dx + m[1] * dy + m[2] * dz + 0.5F;
		out[offset + 1] = m[3] * dx + m[4] * dy + m[5] * dz + 0.5F;
		out[offset + 2] = m[6] * dx + m[7] * dy + m[8] * dz + 0.5F;
	}

	/** Per-side neighbour occlusion of one block, looked up once per side. */
	private static final class Culling {
		private final BlockGetter level;
		private final BlockPos pos;
		private final BlockState state;
		private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		private int known;
		private int fullyHidden;
		/** Partial occluder face of the neighbour per world side, or null for none. */
		private final VoxelShape[] partial = new VoxelShape[6];

		Culling(BlockGetter level, BlockPos pos, BlockState state) {
			this.level = level;
			this.pos = pos;
			this.state = state;
		}

		/** True when the quad at {@code positions} (block space, already turned) on world {@code side} is covered. */
		boolean hidden(Direction side, float[] positions) {
			int bit = 1 << side.ordinal();
			if ((known & bit) == 0) {
				known |= bit;
				resolve(side);
			}
			if ((fullyHidden & bit) != 0) return true;
			VoxelShape occluder = partial[side.ordinal()];
			if (occluder == null) return false;
			return !Shapes.joinIsNotEmpty(quadShape(side, positions), occluder, BooleanOp.ONLY_FIRST);
		}

		private void resolve(Direction side) {
			neighbor.setWithOffset(pos, side);
			BlockState neighborState = level.getBlockState(neighbor);
			if (!Block.shouldRenderFace(state, neighborState, side)) {
				fullyHidden |= 1 << side.ordinal();
				return;
			}
			VoxelShape face;
			if (neighborState.getBlock() instanceof com.yeyito.littlechemistry.content.DynamicCarrierBlock) {
				face = DynamicBlockOcclusion.occluder(level, neighbor.immutable(), neighborState, side.getOpposite())
						.getFaceShape(side.getOpposite());
			} else {
				face = neighborState.getFaceOcclusionShape(side.getOpposite());
			}
			if (face.isEmpty()) return;
			if (Block.isShapeFullBlock(face)) {
				fullyHidden |= 1 << side.ordinal();
				return;
			}
			partial[side.ordinal()] = face;
		}

		/** The quad's footprint on its side, as a face shape spanning the side's axis like vanilla's. */
		private static VoxelShape quadShape(Direction side, float[] positions) {
			double minX = 1, minY = 1, minZ = 1, maxX = 0, maxY = 0, maxZ = 0;
			for (int corner = 0; corner < 4; corner++) {
				float x = positions[corner * 3];
				float y = positions[corner * 3 + 1];
				float z = positions[corner * 3 + 2];
				minX = Math.min(minX, x);
				minY = Math.min(minY, y);
				minZ = Math.min(minZ, z);
				maxX = Math.max(maxX, x);
				maxY = Math.max(maxY, y);
				maxZ = Math.max(maxZ, z);
			}
			switch (side.getAxis()) {
				case X -> {
					minX = 0;
					maxX = 1;
				}
				case Y -> {
					minY = 0;
					maxY = 1;
				}
				default -> {
					minZ = 0;
					maxZ = 1;
				}
			}
			if (maxX - minX <= 1.0E-6 || maxY - minY <= 1.0E-6 || maxZ - minZ <= 1.0E-6) return Shapes.empty();
			return Shapes.box(Math.max(0, minX), Math.max(0, minY), Math.max(0, minZ),
					Math.min(1, maxX), Math.min(1, maxY), Math.min(1, maxZ));
		}
	}
}
