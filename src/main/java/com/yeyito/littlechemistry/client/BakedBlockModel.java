package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockOcclusion;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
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
 */
final class BakedBlockModel extends WrapperBlockStateModel {
	BakedBlockModel(BlockStateModel wrapped) {
		super(wrapped);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
			RandomSource random, Predicate<@Nullable Direction> cullTest) {
		if (!BakedBlocks.enabled() || !BakedBlockAtlas.ready()) return;
		if (!(level.getBlockEntityRenderData(pos) instanceof DynamicBlockEntity.RenderData data)) return;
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
			emitter.shadeMode(axisAligned ? ShadeMode.VANILLA : ShadeMode.ENHANCED);
			emitter.cullFace(null);
			emitter.nominalFace(side);
			emitter.emit();
		}, look, plan, level, pos, state);
		BakedBlocks.BakeStats.quadsEmitted(quads);
		BakedBlocks.BakeStats.BLOCKS_EMITTED.incrementAndGet();
	}

	/** One finished quad: block-space corners (x, y, z each), atlas UVs (u, v each), and how it draws. */
	@FunctionalInterface
	interface QuadSink {
		void quad(float[] positions, float[] uvs, ChunkSectionLayer layer, boolean emissive, boolean axisAligned,
				@Nullable Direction side);
	}

	static int emit(QuadSink sink, BakedBlocks.Look look, BakedBlocks.Plan plan, BlockGetter level, BlockPos pos,
			BlockState state) {
		float[] positions = new float[12];
		float[] uvs = new float[8];
		Culling culling = new Culling(level, pos, state);
		int emitted = 0;
		Direction facing = look.facing();
		for (DynamicBlockMeshes.Group group : look.mesh().groups()) {
			DynamicBlockTexture texture = DynamicBlockEntityRenderer.textureForState(look.model(), group.textureId(),
					look.visualState());
			if (!plan.bakesTexture(texture.hash())) continue;
			BakedBlockAtlas.Slot slot = BakedBlockAtlas.slot(texture.hash());
			if (slot == null) continue;
			float[] data = group.vertices();
			for (int quad = 0; quad + DynamicBlockMeshes.STRIDE * 4 <= data.length; quad += DynamicBlockMeshes.STRIDE * 4) {
				int cull = (int) data[quad + 9];
				Direction side = cull < 0 ? null
						: DynamicCarrierBlock.orientFromNorth(Direction.values()[cull], facing);
				if (side != null && culling.hidden(side, data, quad, facing)) continue;
				for (int corner = 0; corner < 4; corner++) {
					int vertex = quad + corner * DynamicBlockMeshes.STRIDE;
					float x = data[vertex];
					float z = data[vertex + 2];
					positions[corner * 3] = turnX(x, z, facing);
					positions[corner * 3 + 1] = data[vertex + 1];
					positions[corner * 3 + 2] = turnZ(x, z, facing);
					uvs[corner * 2] = BakedBlockAtlas.u(slot, data[vertex + 3]);
					uvs[corner * 2 + 1] = BakedBlockAtlas.v(slot, data[vertex + 4]);
				}
				float normalX = data[quad + 5];
				float normalY = data[quad + 6];
				float normalZ = data[quad + 7];
				boolean axisAligned = Math.abs(normalX) + Math.abs(normalY) + Math.abs(normalZ) > 0.999F
						&& (normalX == 0 ? 0 : 1) + (normalY == 0 ? 0 : 1) + (normalZ == 0 ? 0 : 1) == 1;
				sink.quad(positions, uvs, slot.layer(), look.emissive(), axisAligned, side);
				emitted++;
			}
		}
		return emitted;
	}

	/** Model x (north-authored, 0..1) after turning the block to {@code facing} about its centre. */
	static float turnX(float x, float z, Direction facing) {
		return switch (facing) {
			case EAST -> 1 - z;
			case SOUTH -> 1 - x;
			case WEST -> z;
			default -> x;
		};
	}

	static float turnZ(float x, float z, Direction facing) {
		return switch (facing) {
			case EAST -> x;
			case SOUTH -> 1 - z;
			case WEST -> 1 - x;
			default -> z;
		};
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

		boolean hidden(Direction side, float[] data, int quad, Direction facing) {
			int bit = 1 << side.ordinal();
			if ((known & bit) == 0) {
				known |= bit;
				resolve(side);
			}
			if ((fullyHidden & bit) != 0) return true;
			VoxelShape occluder = partial[side.ordinal()];
			if (occluder == null) return false;
			return !Shapes.joinIsNotEmpty(quadShape(side, data, quad, facing), occluder, BooleanOp.ONLY_FIRST);
		}

		private void resolve(Direction side) {
			neighbor.setWithOffset(pos, side);
			BlockState neighborState = level.getBlockState(neighbor);
			if (!Block.shouldRenderFace(state, neighborState, side)) {
				fullyHidden |= 1 << side.ordinal();
				return;
			}
			VoxelShape face;
			if (neighborState.getBlock() instanceof DynamicCarrierBlock) {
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
		private static VoxelShape quadShape(Direction side, float[] data, int quad, Direction facing) {
			double minX = 1, minY = 1, minZ = 1, maxX = 0, maxY = 0, maxZ = 0;
			for (int corner = 0; corner < 4; corner++) {
				int vertex = quad + corner * DynamicBlockMeshes.STRIDE;
				float x = turnX(data[vertex], data[vertex + 2], facing);
				float y = data[vertex + 1];
				float z = turnZ(data[vertex], data[vertex + 2], facing);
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
