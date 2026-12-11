package com.yeyito.littlechemistry.modifier;

import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Every modifier the game knows: those hosts register in code at startup (same on server and clients), and those
 * invented content carries in its alchemy (bound from the catalog on every side whenever it changes). Ids are unique
 * across both; a host's own wins if invented content ever reused one.
 */
public final class ModifierRegistry {
	/** A known modifier and where it comes from. */
	public record Known(DynamicModifierSpec spec, @Nullable String host, @Nullable DynamicContentDefinition owner) {
		public boolean invented() {
			return owner != null;
		}
	}

	private static final Map<String, Known> HOSTED = new LinkedHashMap<>();
	private static final Map<String, ModifierHandler> HANDLERS = new LinkedHashMap<>();
	private static volatile Map<String, Known> invented = Map.of();
	private static volatile Map<String, Known> all = Map.of();

	private ModifierRegistry() {
	}

	/** Registers a host's hand-made modifier (call from common init, before worlds load). */
	public static synchronized void register(String host, DynamicModifierSpec spec) {
		spec.requireUseful();
		if (HOSTED.containsKey(spec.id())) {
			throw new IllegalArgumentException("Modifier '" + spec.id() + "' is already registered by "
					+ HOSTED.get(spec.id()).host());
		}
		HOSTED.put(spec.id(), new Known(spec, host, null));
		refresh();
	}

	/** Replaces a host's modifiers (e.g. after reloading its data file). */
	public static synchronized void replaceHosted(String host, Collection<DynamicModifierSpec> specs) {
		HOSTED.values().removeIf(known -> host.equals(known.host()));
		for (DynamicModifierSpec spec : specs) register(host, spec);
		refresh();
	}

	/** A handler for rule actions {@code behavior} with this key (host modifiers' escape hatch). */
	public static synchronized void handler(String key, ModifierHandler handler) {
		HANDLERS.put(key, handler);
	}

	static synchronized @Nullable ModifierHandler handler(String key) {
		return HANDLERS.get(key);
	}

	/** Binds invented modifiers to the catalog; called whenever this process's catalog changes. */
	public static void rebind(Collection<DynamicContentDefinition> definitions) {
		Map<String, Known> next = new LinkedHashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAlchemy alchemy = definition.alchemy();
			if (alchemy == null) continue;
			for (DynamicModifierSpec spec : alchemy.modifiers()) next.putIfAbsent(spec.id(), new Known(spec, definition.host(), definition));
		}
		synchronized (ModifierRegistry.class) {
			invented = Map.copyOf(next);
			refresh();
		}
	}

	private static void refresh() {
		Map<String, Known> merged = new LinkedHashMap<>(invented);
		merged.putAll(HOSTED);
		all = Map.copyOf(merged);
	}

	public static @Nullable Known find(String id) {
		return id == null ? null : all.get(id);
	}

	public static @Nullable DynamicModifierSpec spec(String id) {
		Known known = find(id);
		return known == null ? null : known.spec();
	}

	/** Every known modifier, hosts' first in registration order, then invented ones. */
	public static List<Known> all() {
		List<Known> result = new ArrayList<>();
		synchronized (ModifierRegistry.class) {
			result.addAll(HOSTED.values());
			for (Known known : invented.values()) if (!HOSTED.containsKey(known.spec().id())) result.add(known);
		}
		return result;
	}

	public static synchronized List<Known> hosted() {
		return List.copyOf(HOSTED.values());
	}

	/** A weighted pick (weight > 0) among modifiers matching {@code filter}, or null. */
	public static @Nullable DynamicModifierSpec pick(RandomSource random, Predicate<DynamicModifierSpec> filter) {
		List<DynamicModifierSpec> candidates = new ArrayList<>();
		int total = 0;
		for (Known known : all()) {
			DynamicModifierSpec spec = known.spec();
			if (spec.weight() <= 0 || !filter.test(spec)) continue;
			candidates.add(spec);
			total += spec.weight();
		}
		if (total <= 0) return null;
		int roll = random.nextInt(total);
		for (DynamicModifierSpec spec : candidates) {
			roll -= spec.weight();
			if (roll < 0) return spec;
		}
		return candidates.getLast();
	}
}
