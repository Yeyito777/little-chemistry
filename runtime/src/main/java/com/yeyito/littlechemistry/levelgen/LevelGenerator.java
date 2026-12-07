package com.yeyito.littlechemistry.levelgen;

/**
 * Generated code that builds a realm chunk by chunk (terrain {@code DynamicRealmTerrain.generated("Name")}). One
 * instance serves every chunk on many world-generation threads at once, so it must be a pure function of the seed and
 * the chunk's position: no fields, no static mutable state, no world access, no clocks or unseeded randomness. Cross-chunk
 * layout comes from pure functions of absolute coordinates ({@link LevelNoise}, {@link LevelGrid}, {@link LevelRooms},
 * {@link LevelMaze}), cached with {@link LevelMemo}. See {@code reference/contracts/levelgen.md}.
 */
public interface LevelGenerator {
	/** Once per realm and seed, before any chunk: register large authored pieces. */
	default void setup(LevelSetup setup) {
	}

	/** Fills one 16x16 chunk column of the level (absolute coordinates; writes outside the chunk are ignored). */
	void generate(LevelCanvas canvas);

	/**
	 * Which of the realm's biomes (0-based index of its {@code withBiome} list) covers block (x, y, z), sampled every 4
	 * blocks; -1 lets the realm's own weighted biome patches decide. Pure, like {@link #generate}.
	 */
	default int biome(long seed, int x, int y, int z) {
		return -1;
	}
}
