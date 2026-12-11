package com.yeyito.littlechemistry.modifier;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Blocks a {@code trail_block} action leaves (frost, oil, ash): placed only into air or replaceable non-fluid spots,
 * reverted when their time is up or the server stops. At most {@link #MAX} at once.
 */
final class TemporaryBlocks {
	static final int MAX = 4096;
	private static final List<Placed> PLACED = new ArrayList<>();

	private record Placed(ServerLevel level, BlockPos pos, BlockState placed, BlockState original, long until) {
	}

	private TemporaryBlocks() {
	}

	static void place(ServerLevel level, BlockPos pos, BlockState state, int ticks) {
		if (PLACED.size() >= MAX || !level.isLoaded(pos)) return;
		BlockState current = level.getBlockState(pos);
		if (!(current.isAir() || current.canBeReplaced()) || !current.getFluidState().isEmpty()) return;
		if (current.getBlock() == state.getBlock() || !state.canSurvive(level, pos)) return;
		if (!level.setBlock(pos, state, Block.UPDATE_ALL)) return;
		PLACED.add(new Placed(level, pos.immutable(), state, current, ModifierEngine.now() + Math.max(1, ticks)));
	}

	static void tick(MinecraftServer server) {
		if (PLACED.isEmpty() || server.getTickCount() % 5 != 0) return;
		long now = ModifierEngine.now();
		Iterator<Placed> iterator = PLACED.iterator();
		while (iterator.hasNext()) {
			Placed placed = iterator.next();
			if (placed.until() > now) continue;
			if (!placed.level().isLoaded(placed.pos())) continue;
			revert(placed);
			iterator.remove();
		}
	}

	static void revertAll(MinecraftServer server) {
		for (Placed placed : PLACED) if (placed.level().isLoaded(placed.pos())) revert(placed);
		PLACED.clear();
	}

	private static void revert(Placed placed) {
		if (placed.level().getBlockState(placed.pos()) == placed.placed()) {
			placed.level().setBlock(placed.pos(), placed.original(), Block.UPDATE_ALL);
		}
	}

	static int count() {
		return PLACED.size();
	}
}
