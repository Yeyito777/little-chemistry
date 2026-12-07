package com.yeyito.littlechemistry.levelgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.dimension.RealmBiomeSource;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.stream.Stream;

/** A generated level's biomes: the generator's {@code biome(...)} where it answers, else the realm's weighted patches. */
public final class LevelBiomeSource extends BiomeSource implements BiomeResolver {
	public static final MapCodec<LevelBiomeSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.STRING.fieldOf("realm").forGetter(source -> source.realm),
			Biome.CODEC.listOf().fieldOf("biomes").forGetter(source -> source.biomes),
			Codec.INT.listOf().fieldOf("weights").forGetter(source -> source.weights),
			Codec.LONG.fieldOf("seed").forGetter(source -> source.seed)
	).apply(instance, LevelBiomeSource::new));

	private final String realm;
	private final List<Holder<Biome>> biomes;
	private final List<Integer> weights;
	private final long seed;
	private final RealmBiomeSource patches;

	LevelBiomeSource(String realm, List<Holder<Biome>> biomes, List<Integer> weights, long seed) {
		this.realm = realm;
		this.biomes = List.copyOf(biomes);
		this.weights = List.copyOf(weights);
		this.seed = seed;
		this.patches = new RealmBiomeSource(biomes, weights, seed);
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
		LevelGenerators.Handle handle = LevelGenerators.existing(realm);
		int index = handle == null ? -1 : handle.biome(quartX << 2, quartY << 2, quartZ << 2);
		if (index < 0 || index >= biomes.size()) index = patches.index(quartX, quartZ);
		return biomes.get(index);
	}
}
