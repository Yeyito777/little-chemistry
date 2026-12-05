package com.yeyito.littlechemistry.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * One of five fixed features added to every biome at bootstrap (data pack {@code worldgen/feature/invented_*} and
 * {@code placed_feature/invented_*}). Each run reads the live {@link WorldgenIndex}, so an invention committed while the
 * server runs appears in every chunk generated afterwards with no data pack reload, and a deleted one simply stops.
 * Runs on world-generation threads: it only reads immutable snapshots.
 */
public record InventedFeature(Phase phase) implements Feature {
	public static final MapCodec<InventedFeature> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Phase.CODEC.fieldOf("phase").forGetter(InventedFeature::phase)).apply(instance, InventedFeature::new));

	public enum Phase implements StringRepresentable {
		UNDERGROUND_STRUCTURES("underground_structures"),
		SURFACE_STRUCTURES("surface_structures"),
		ORES("ores"),
		UNDERGROUND_DECORATION("underground_decoration"),
		VEGETAL_DECORATION("vegetal_decoration");

		public static final Codec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);
		private final String serializedName;

		Phase(String serializedName) {
			this.serializedName = serializedName;
		}

		@Override
		public String getSerializedName() {
			return serializedName;
		}
	}

	@Override
	public MapCodec<InventedFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		WorldgenIndex index = NaturalWorldgen.index();
		if (index.isEmpty()) return false;
		ChunkPos chunk = ChunkPos.containing(origin);
		String dimension = level.getLevel().dimension().identifier().toString();
		long started = System.nanoTime();
		int placed;
		try {
			placed = switch (phase) {
				case UNDERGROUND_STRUCTURES -> WorldgenPlacer.structures(level, chunk, dimension, index.undergroundStructures());
				case SURFACE_STRUCTURES -> WorldgenPlacer.structures(level, chunk, dimension, index.surfaceStructures());
				case ORES -> WorldgenPlacer.ores(level, chunk, dimension, index.ores());
				case UNDERGROUND_DECORATION -> WorldgenPlacer.patches(level, chunk, dimension, index.undergroundPatches());
				case VEGETAL_DECORATION -> WorldgenPlacer.patches(level, chunk, dimension, index.surfacePatches());
			};
		} catch (RuntimeException failure) {
			// Never fail chunk generation over an invention.
			LittleChemistry.LOGGER.warn("Natural generation ({}) failed in chunk {}", phase.getSerializedName(), chunk, failure);
			return false;
		}
		NaturalWorldgen.STATS.chunk(phase, System.nanoTime() - started);
		return placed > 0;
	}
}
