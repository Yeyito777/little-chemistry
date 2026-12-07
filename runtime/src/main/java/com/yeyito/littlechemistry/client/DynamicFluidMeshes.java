package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Fluid meshes against a generated block depend on its definition (see {@code DynamicBlockOcclusion}), so a catalog
 * change re-meshes the sections where loaded generated blocks touch fluid. Nothing else in the chunk mesh depends on
 * the catalog.
 */
final class DynamicFluidMeshes {
	private DynamicFluidMeshes() {
	}

	static void refresh(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null || client.player == null) return;
		int centerX = SectionPos.blockToSectionCoord(client.player.getBlockX());
		int centerZ = SectionPos.blockToSectionCoord(client.player.getBlockZ());
		int radius = client.options.getEffectiveRenderDistance() + 1;
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		for (int chunkX = centerX - radius; chunkX <= centerX + radius; chunkX++) {
			for (int chunkZ = centerZ - radius; chunkZ <= centerZ + radius; chunkZ++) {
				LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
				if (chunk == null) continue;
				for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
					if (!(blockEntity instanceof DynamicBlockEntity)) continue;
					BlockPos position = blockEntity.getBlockPos();
					for (Direction direction : Direction.values()) {
						if (!level.getFluidState(neighbor.setWithOffset(position, direction)).isEmpty()) {
							level.sendBlockUpdated(position, blockEntity.getBlockState(), blockEntity.getBlockState(), 0);
							break;
						}
					}
				}
			}
		}
	}
}
