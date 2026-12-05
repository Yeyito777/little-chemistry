package com.yeyito.littlechemistry.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One entry of the world's trait vocabulary: a name, what its value means, and a description later inventions read
 * to reuse it. Built-in traits live in {@link DynamicTraitRegistry}; an invention coins a new one with
 * {@link DynamicTraitSet#coin}. {@code distinctFrom} names existing traits this one deliberately differs from, which
 * silences verify's near-duplicate check for them.
 */
public record DynamicTraitDefinition(String name, DynamicTraitType type, String description, List<String> distinctFrom) {
	public static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{1,31}");
	public static final int MAX_DESCRIPTION = 160;
	public static final int MAX_DISTINCT = 4;

	private static final Codec<DynamicTraitType> TYPE_CODEC = Codec.STRING.xmap(DynamicTraitType::parse,
			DynamicTraitType::serializedName);
	public static final Codec<DynamicTraitDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("name").forGetter(DynamicTraitDefinition::name),
			TYPE_CODEC.fieldOf("type").forGetter(DynamicTraitDefinition::type),
			Codec.STRING.fieldOf("description").forGetter(DynamicTraitDefinition::description),
			Codec.STRING.listOf(0, MAX_DISTINCT).optionalFieldOf("distinctFrom", List.of())
					.forGetter(DynamicTraitDefinition::distinctFrom)
	).apply(instance, DynamicTraitDefinition::new));
	public static final StreamCodec<ByteBuf, DynamicTraitDefinition> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(32), DynamicTraitDefinition::name,
			ByteBufCodecs.VAR_INT.map(index -> DynamicTraitType.values()[Math.floorMod(index, 3)], DynamicTraitType::ordinal),
			DynamicTraitDefinition::type,
			ByteBufCodecs.stringUtf8(MAX_DESCRIPTION * 4), DynamicTraitDefinition::description,
			ByteBufCodecs.stringUtf8(32).apply(ByteBufCodecs.list(MAX_DISTINCT)), DynamicTraitDefinition::distinctFrom,
			DynamicTraitDefinition::new);

	public DynamicTraitDefinition {
		if (name == null || !NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("Trait names are snake_case [a-z][a-z0-9_]{1,31}: " + name);
		}
		if (type == null) throw new IllegalArgumentException("Trait " + name + " needs a value type");
		description = description == null ? "" : description.strip();
		if (description.isEmpty() || description.length() > MAX_DESCRIPTION) {
			throw new IllegalArgumentException("Trait " + name + " needs a description of 1-" + MAX_DESCRIPTION
					+ " characters saying what it means and what its value is");
		}
		distinctFrom = distinctFrom == null ? List.of() : List.copyOf(distinctFrom);
		if (distinctFrom.size() > MAX_DISTINCT) {
			throw new IllegalArgumentException("Trait " + name + " lists more than " + MAX_DISTINCT + " distinctFrom names");
		}
	}

	public static DynamicTraitDefinition of(String name, DynamicTraitType type, String description) {
		return new DynamicTraitDefinition(name, type, description, List.of());
	}

	/** Declares that this trait is deliberately not the same as these existing (similar-sounding) traits. */
	public DynamicTraitDefinition distinctFrom(String... others) {
		List<String> all = new ArrayList<>(distinctFrom);
		for (String other : others) if (!all.contains(other)) all.add(other);
		return new DynamicTraitDefinition(name, type, description, all);
	}
}
