package com.yeyito.littlechemistry.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The traits something has, with optional values, plus the traits it coins for the world's vocabulary. Stored as the
 * {@code little_chemistry:traits} item component: a definition puts it on every stack it makes with
 * {@code builder.component(DynamicTraits.COMPONENT, DynamicTraitSet.of("magnetic").with("metal", "pyrite"))}, and its
 * placed blocks, fluids, entities, and effects answer the same traits. Behavior can also give one stack (even a vanilla
 * one) its own traits with {@link DynamicTraits#set}.
 *
 * <p>Values are strings: "" for a trait without one, a canonical decimal for numbers, a short word for text. The
 * registry says how to read each.</p>
 */
public record DynamicTraitSet(Map<String, String> values, List<DynamicTraitDefinition> coined) {
	public static final int MAX_TRAITS = 24;
	public static final int MAX_COINED = 4;
	public static final int MAX_VALUE = 32;
	public static final DynamicTraitSet EMPTY = new DynamicTraitSet(Map.of(), List.of());

	public static final Codec<DynamicTraitSet> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("values").forGetter(DynamicTraitSet::values),
			DynamicTraitDefinition.CODEC.listOf(0, MAX_COINED).optionalFieldOf("coined", List.of())
					.forGetter(DynamicTraitSet::coined)
	).apply(instance, DynamicTraitSet::new));
	public static final StreamCodec<ByteBuf, DynamicTraitSet> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(size -> new TreeMap<>(), ByteBufCodecs.stringUtf8(32),
					ByteBufCodecs.stringUtf8(MAX_VALUE * 4), MAX_TRAITS), DynamicTraitSet::values,
			DynamicTraitDefinition.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_COINED)), DynamicTraitSet::coined,
			DynamicTraitSet::new);

	public DynamicTraitSet {
		TreeMap<String, String> sorted = new TreeMap<>();
		if (values != null) {
			for (Map.Entry<String, String> entry : values.entrySet()) {
				String name = entry.getKey();
				if (name == null || !DynamicTraitDefinition.NAME.matcher(name).matches()) {
					throw new IllegalArgumentException("Trait names are snake_case [a-z][a-z0-9_]{1,31}: " + name);
				}
				String value = entry.getValue() == null ? "" : entry.getValue().strip();
				if (value.length() > MAX_VALUE) {
					throw new IllegalArgumentException("Trait " + name + " value is longer than " + MAX_VALUE + " characters");
				}
				sorted.put(name, value);
			}
		}
		if (sorted.size() > MAX_TRAITS) throw new IllegalArgumentException("At most " + MAX_TRAITS + " traits");
		values = Collections.unmodifiableMap(sorted);
		coined = coined == null ? List.of() : List.copyOf(coined);
		if (coined.size() > MAX_COINED) {
			throw new IllegalArgumentException("One invention coins at most " + MAX_COINED + " new traits");
		}
	}

	/** Traits without values (flags, or numbers/text left at their default). */
	public static DynamicTraitSet of(String... names) {
		DynamicTraitSet set = EMPTY;
		for (String name : names) set = set.with(name);
		return set;
	}

	public DynamicTraitSet with(String name) {
		return with(name, "");
	}

	public DynamicTraitSet with(String name, double value) {
		return with(name, number(value));
	}

	public DynamicTraitSet with(String name, String value) {
		TreeMap<String, String> next = new TreeMap<>(values);
		next.put(name, value == null ? "" : value);
		return new DynamicTraitSet(next, coined);
	}

	public DynamicTraitSet without(String name) {
		if (!values.containsKey(name)) return this;
		TreeMap<String, String> next = new TreeMap<>(values);
		next.remove(name);
		return new DynamicTraitSet(next, coined);
	}

	/** Adds a new trait to the world's vocabulary (it still has to be given with {@code with} to apply here). */
	public DynamicTraitSet coin(String name, DynamicTraitType type, String description) {
		return coin(DynamicTraitDefinition.of(name, type, description));
	}

	public DynamicTraitSet coin(DynamicTraitDefinition definition) {
		List<DynamicTraitDefinition> next = new ArrayList<>();
		for (DynamicTraitDefinition existing : coined) if (!existing.name().equals(definition.name())) next.add(existing);
		next.add(definition);
		return new DynamicTraitSet(values, next);
	}

	public boolean has(String name) {
		return values.containsKey(name);
	}

	public boolean isEmpty() {
		return values.isEmpty() && coined.isEmpty();
	}

	/** The trait's raw value: null when absent, "" when present without one. */
	public String raw(String name) {
		return values.get(name);
	}

	/** The number a trait carries: 0 when absent, 1 when present without a numeric value. */
	public double value(String name) {
		return numeric(values.get(name));
	}

	/** {@code other}'s traits over this one's (values from {@code other} win); coined lists are concatenated. */
	public DynamicTraitSet merge(DynamicTraitSet other) {
		if (other == null || other.values.isEmpty() && other.coined.isEmpty()) return this;
		if (values.isEmpty() && coined.isEmpty()) return other;
		TreeMap<String, String> next = new TreeMap<>(values);
		next.putAll(other.values);
		List<DynamicTraitDefinition> allCoined = new ArrayList<>(coined);
		allCoined.addAll(other.coined);
		if (next.size() > MAX_TRAITS) {
			while (next.size() > MAX_TRAITS) next.pollLastEntry();
		}
		return new DynamicTraitSet(next, allCoined.size() > MAX_COINED ? allCoined.subList(0, MAX_COINED) : allCoined);
	}

	static double numeric(String raw) {
		if (raw == null) return 0.0;
		if (raw.isEmpty()) return 1.0;
		try {
			double parsed = Double.parseDouble(raw);
			return Double.isFinite(parsed) ? parsed : 1.0;
		} catch (NumberFormatException notNumber) {
			return 1.0;
		}
	}

	static String number(double value) {
		if (!Double.isFinite(value)) throw new IllegalArgumentException("Trait values must be finite numbers");
		if (value == Math.rint(value) && Math.abs(value) < 1e15) return Long.toString((long) value);
		return Double.toString(value);
	}

	@Override
	public String toString() {
		StringBuilder text = new StringBuilder();
		for (Map.Entry<String, String> entry : values.entrySet()) {
			if (!text.isEmpty()) text.append(", ");
			text.append(entry.getKey());
			if (!entry.getValue().isEmpty()) text.append('(').append(entry.getValue()).append(')');
		}
		return text.toString();
	}
}
