package com.yeyito.littlechemistry.trait;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The world's trait vocabulary: the built-in traits plus every trait an invention in the catalog has coined, and an
 * index of each definition's declared traits. Rebuilt lazily whenever the visible catalog changes (one pass over its
 * definitions' component JSON), so lookups are a map read.
 */
public final class DynamicTraitRegistry {
	public static final String COMPONENT_KEY = "little_chemistry:traits";
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry");

	/** Built-in vocabulary; core systems and vanilla defaults use these names. */
	public static final List<DynamicTraitDefinition> BUILT_IN = List.of(
			builtIn("heat_source", DynamicTraitType.NUMBER, "Gives off heat; value = heat level 1-15 (torch 4, campfire 8, lava 15). Heat checks (DynamicTraits.heatAt) count it."),
			builtIn("cold", DynamicTraitType.NUMBER, "Gives off cold or is frozen; value = cold level 1-15 (snow 2, ice 4, blue ice 10)."),
			builtIn("fuel", DynamicTraitType.NUMBER, "Burns as fuel; value = burn time in ticks (coal 1600). Furnaces burn any stack with it."),
			builtIn("flammable", DynamicTraitType.FLAG, "Catches fire and burns away (wood, wool, paper)."),
			builtIn("explosive", DynamicTraitType.NUMBER, "Can explode; value = explosion power (TNT 4, creeper 3)."),
			builtIn("conductive", DynamicTraitType.FLAG, "Conducts electricity or redstone-like energy (metals, redstone, water)."),
			builtIn("magnetic", DynamicTraitType.NUMBER, "Attracted by magnets (iron, nickel, lodestone); value = strength, 1 if unset. Magnet pulls move it."),
			builtIn("metal", DynamicTraitType.TEXT, "Made of metal; value = which metal (iron, gold, copper, netherite, or an invented one)."),
			builtIn("gem", DynamicTraitType.TEXT, "A gemstone or crystal; value = which gem (diamond, emerald, amethyst...)."),
			builtIn("sharp", DynamicTraitType.FLAG, "Has a cutting edge or point (swords, axes, shears, thorns)."),
			builtIn("edible", DynamicTraitType.FLAG, "Can be eaten or drunk."),
			builtIn("organic", DynamicTraitType.FLAG, "Living or once-living matter (wood, plants, meat, mobs)."),
			builtIn("toxic", DynamicTraitType.NUMBER, "Poisonous to touch or eat; value = potency 1-5."),
			builtIn("radioactive", DynamicTraitType.NUMBER, "Emits radiation; value = radiation level 1-15."),
			builtIn("holy", DynamicTraitType.NUMBER, "Blessed or sacred; harms the cursed and undead; value = potency."),
			builtIn("cursed", DynamicTraitType.NUMBER, "Cursed, unholy, or undead; value = potency."),
			builtIn("magical", DynamicTraitType.NUMBER, "Holds magic; value = mana it carries or channels."),
			builtIn("luminous", DynamicTraitType.NUMBER, "Gives off light; value = light level 1-15."),
			builtIn("liquid", DynamicTraitType.FLAG, "Is or holds a liquid (buckets, bottles, fluids)."),
			builtIn("heavy", DynamicTraitType.NUMBER, "Unusually dense or heavy; value = weight in kg for one block or item."),
			builtIn("insulating", DynamicTraitType.FLAG, "Blocks heat, cold, and electricity (wool, rubber, glass)."),
			builtIn("electric", DynamicTraitType.NUMBER, "Carries or stores electric charge; value = charge or voltage level 1-15."));

	private static final Map<String, DynamicTraitDefinition> BUILT_IN_BY_NAME;

	static {
		Map<String, DynamicTraitDefinition> byName = new LinkedHashMap<>();
		for (DynamicTraitDefinition definition : BUILT_IN) byName.put(definition.name(), definition);
		BUILT_IN_BY_NAME = Collections.unmodifiableMap(byName);
	}

	private record Snapshot(List<DynamicContentDefinition> catalog, Map<String, DynamicTraitSet> byDefinition,
			Map<String, DynamicTraitDefinition> vocabulary, Map<String, String> coinedBy) {
	}

	private static volatile Snapshot snapshot = new Snapshot(null, Map.of(), BUILT_IN_BY_NAME, Map.of());

	private DynamicTraitRegistry() {
	}

	private static DynamicTraitDefinition builtIn(String name, DynamicTraitType type, String description) {
		return DynamicTraitDefinition.of(name, type, description);
	}

	public static boolean isBuiltIn(String name) {
		return BUILT_IN_BY_NAME.containsKey(name);
	}

	/** Every known trait: built-in first, then coined ones in catalog order. */
	public static Collection<DynamicTraitDefinition> all() {
		return current().vocabulary.values();
	}

	public static DynamicTraitDefinition find(String name) {
		return current().vocabulary.get(name);
	}

	/** The definition that coined {@code name}, or null for built-in and unknown traits. */
	public static String coinedBy(String name) {
		return current().coinedBy.get(name);
	}

	/** The traits a definition declares through its component (empty when none). */
	public static DynamicTraitSet declared(DynamicContentDefinition definition) {
		if (definition == null) return DynamicTraitSet.EMPTY;
		Snapshot current = current();
		if (current.catalog != null && DynamicContentCatalog.find(definition.name()) == definition) {
			return current.byDefinition.getOrDefault(definition.name(), DynamicTraitSet.EMPTY);
		}
		return parse(definition);
	}

	/** Catalog definitions declaring {@code trait}, by name. */
	public static List<String> holders(String trait) {
		return current().byDefinition.entrySet().stream().filter(entry -> entry.getValue().has(trait))
				.map(Map.Entry::getKey).sorted().toList();
	}

	/** Every definition's declared traits, by definition name. */
	public static Map<String, DynamicTraitSet> declaredByDefinition() {
		return current().byDefinition;
	}

	static DynamicTraitSet parse(DynamicContentDefinition definition) {
		if (definition.components() == null || definition.components().isEmpty()) return DynamicTraitSet.EMPTY;
		JsonObject json = definition.components().json();
		JsonElement element = json.get(COMPONENT_KEY);
		if (element == null) return DynamicTraitSet.EMPTY;
		return DynamicTraitSet.CODEC.parse(JsonOps.INSTANCE, element).resultOrPartial(error ->
				LOGGER.warn("Traits of {} could not be read: {}", definition.name(), error)).orElse(DynamicTraitSet.EMPTY);
	}

	private static Snapshot current() {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		Snapshot current = snapshot;
		if (current.catalog == catalog) return current;
		synchronized (DynamicTraitRegistry.class) {
			current = snapshot;
			if (current.catalog == catalog) return current;
			Map<String, DynamicTraitSet> byDefinition = new HashMap<>();
			Map<String, DynamicTraitDefinition> vocabulary = new LinkedHashMap<>(BUILT_IN_BY_NAME);
			Map<String, String> coinedBy = new HashMap<>();
			for (DynamicContentDefinition definition : catalog) {
				DynamicTraitSet traits = parse(definition);
				if (traits.isEmpty()) continue;
				byDefinition.put(definition.name(), traits);
				for (DynamicTraitDefinition coined : traits.coined()) {
					if (vocabulary.putIfAbsent(coined.name(), coined) == null) coinedBy.put(coined.name(), definition.name());
				}
			}
			current = new Snapshot(catalog, Collections.unmodifiableMap(byDefinition),
					Collections.unmodifiableMap(vocabulary), Collections.unmodifiableMap(coinedBy));
			snapshot = current;
			return current;
		}
	}
}
