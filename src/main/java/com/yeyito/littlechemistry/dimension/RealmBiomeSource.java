package com.yeyito.littlechemistry.dimension;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.stream.Stream;

/**
 * A realm's biomes laid out in organic regions about 200 blocks across: jittered cells (Worley) over warped coordinates,
 * each cell taking a biome by the biomes' weights. Independent of the terrain noise, so every terrain style (flat,
 * void, the End's islands) gets the same weighted biomes. Nine hashes per 4x4x4 cell; no allocation.
 */
public final class RealmBiomeSource extends BiomeSource implements BiomeResolver {
	public static final MapCodec<RealmBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Biome.CODEC.listOf().fieldOf("biomes").forGetter(source -> source.biomes),
			Codec.INT.listOf().fieldOf("weights").forGetter(source -> source.weights),
			Codec.LONG.fieldOf("seed").forGetter(source -> source.seed)
	).apply(instance, RealmBiomeSource::new));
	/** Region cell size in quarts (4 blocks). */
	private static final int CELL = 48;
	private static final double WARP = 14;

	private final List<Holder<Biome>> biomes;
	private final List<Integer> weights;
	private final long seed;
	private final int totalWeight;

	public RealmBiomeSource(List<Holder<Biome>> biomes, List<Integer> weights, long seed) {
		if (biomes.isEmpty() || biomes.size() != weights.size()) throw new IllegalArgumentException("Realm biomes and weights differ");
		this.biomes = List.copyOf(biomes);
		this.weights = List.copyOf(weights);
		this.seed = seed;
		int total = 0;
		for (int weight : weights) total += Math.max(1, weight);
		this.totalWeight = total;
	}

	@Override
	protected MapCodec<? extends BiomeSource> codec() {
		return CODEC;
	}

	@Override
	protected Stream<Holder<Biome>> collectPossibleBiomes() {
		return biomes.stream();
	}

	@Override
	public BiomeResolver createResolver(Climate.Sampler sampler) {
		return this;
	}

	@Override
	public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
		return biomes.get(index(quartX, quartZ));
	}

	/** Which biome (by list index) covers quart column (x, z); pure, for tests and previews. */
	public int index(int quartX, int quartZ) {
		return index(weights, totalWeight, seed, quartX, quartZ);
	}

	/** The biome index of a realm spec at quart column (x, z) for a seed, without registries (previews). */
	public static int index(DynamicDimensionSpec spec, long seed, int quartX, int quartZ) {
		List<Integer> weights = new java.util.ArrayList<>();
		int total = 0;
		for (DynamicRealmBiome biome : spec.biomes()) {
			weights.add(biome.weight());
			total += Math.max(1, biome.weight());
		}
		return index(weights, total, seed, quartX, quartZ);
	}

	private static int index(List<Integer> weights, int totalWeight, long seed, int quartX, int quartZ) {
		if (weights.size() <= 1) return 0;
		double x = quartX + WARP * (smooth(seed, quartX * 0.07, quartZ * 0.07, 11) - 0.5) * 2;
		double z = quartZ + WARP * (smooth(seed, quartX * 0.07, quartZ * 0.07, 23) - 0.5) * 2;
		int cellX = Math.floorDiv((int) Math.floor(x), CELL);
		int cellZ = Math.floorDiv((int) Math.floor(z), CELL);
		double best = Double.MAX_VALUE;
		long bestHash = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				long hash = hash(cellX + dx, cellZ + dz, seed);
				double pointX = (cellX + dx + ((hash & 0xFFFF) / 65536.0)) * CELL;
				double pointZ = (cellZ + dz + (((hash >>> 16) & 0xFFFF) / 65536.0)) * CELL;
				double distance = (pointX - x) * (pointX - x) + (pointZ - z) * (pointZ - z);
				if (distance < best) {
					best = distance;
					bestHash = hash;
				}
			}
		}
		int draw = (int) Math.floorMod(bestHash >>> 32, (long) totalWeight);
		for (int index = 0; index < weights.size(); index++) {
			draw -= Math.max(1, weights.get(index));
			if (draw < 0) return index;
		}
		return weights.size() - 1;
	}

	/** Smooth value noise in 0..1 (bilinear over hashed lattice points, smoothstep). */
	private static double smooth(long seed, double x, double z, long salt) {
		int x0 = (int) Math.floor(x);
		int z0 = (int) Math.floor(z);
		double fx = x - x0;
		double fz = z - z0;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = unit(seed, x0, z0, salt);
		double b = unit(seed, x0 + 1, z0, salt);
		double c = unit(seed, x0, z0 + 1, salt);
		double d = unit(seed, x0 + 1, z0 + 1, salt);
		return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
	}

	private static double unit(long seed, int x, int z, long salt) {
		return (hash(x, z, seed ^ salt * 0x9E3779B97F4A7C15L) & 0xFFFFFF) / (double) 0x1000000;
	}

	private static long hash(int x, int z, long seed) {
		long value = seed ^ (x * 0x632BE59BD9B4E019L) ^ (z * 0x9E3779B97F4A7C15L);
		value ^= value >>> 33;
		value *= 0xFF51AFD7ED558CCDL;
		value ^= value >>> 33;
		value *= 0xC4CEB9FE1A85EC53L;
		value ^= value >>> 33;
		return value;
	}
}
