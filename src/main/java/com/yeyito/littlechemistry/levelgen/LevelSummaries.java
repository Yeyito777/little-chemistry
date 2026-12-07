package com.yeyito.littlechemistry.levelgen;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Column tops of generated chunks for height queries (spawn heights, structures), computed without the world. */
final class LevelSummaries {
	private static final Map<LevelBinding, Map<Long, short[]>> TOPS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	private LevelSummaries() {
	}

	/** Highest non-air y written at column (x, z), or {@code minY - 1}. */
	static int top(LevelBinding binding, int x, int z) {
		Map<Long, short[]> tops = TOPS.computeIfAbsent(binding, ignored -> new ConcurrentHashMap<>());
		long key = ((long) (x >> 4) << 32) | ((z >> 4) & 0xFFFFFFFFL);
		short[] chunk = tops.get(key);
		if (chunk == null) {
			chunk = new short[256];
			try {
				LevelCanvas canvas = binding.run(x >> 4, z >> 4, LevelBinding.CHUNK_NANOS);
				for (int lz = 0; lz < 16; lz++) {
					for (int lx = 0; lx < 16; lx++) chunk[lz * 16 + lx] = (short) (canvas.top(canvas.minX() + lx, canvas.minZ() + lz) - binding.minY);
				}
			} catch (RuntimeException | LevelBudget.Exceeded | StackOverflowError failure) {
				java.util.Arrays.fill(chunk, (short) 0);
			}
			if (tops.size() > 4096) tops.clear();
			tops.put(key, chunk);
		}
		return binding.minY + chunk[(z & 15) * 16 + (x & 15)];
	}
}
