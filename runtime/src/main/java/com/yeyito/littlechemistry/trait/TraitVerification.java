package com.yeyito.littlechemistry.trait;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.content.DynamicItemComponents;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** {@code verify} checks of an invention's traits and of the trait names its behavior asks about. */
public final class TraitVerification {
	private static final Pattern CALL = Pattern.compile(
			"\\b(?:DynamicTraits|Sensors)\\s*\\.\\s*(has|value|text|set|remove|fieldAt|pull|entitiesWith|blocksWith|"
					+ "traitCount|traitBlocks|traitEntities|traitItems)\\s*\\(");
	private static final Pattern LITERAL = Pattern.compile("\"([^\"\\\\]{1,40})\"");
	private static final Pattern FILTER = Pattern.compile("\"trait:([^\"\\\\]{1,40})\"");

	private TraitVerification() {
	}

	/** Every problem at once, phrased for the model; empty when the traits are coherent. */
	public static List<String> problems(GeneratedContentSpec spec) {
		return problems(declared(spec.components()), spec.behaviorSource(), vocabulary(), connectionTraits(spec));
	}

	/** Block-connection trait names ({@code DynamicBlockConnections.traits}), which also use "trait:" strings. */
	static Set<String> connectionTraits(GeneratedContentSpec spec) {
		Set<String> names = new java.util.HashSet<>();
		if (spec.connections() != null) names.addAll(spec.connections().traits());
		for (com.yeyito.littlechemistry.content.DynamicContentDefinition definition
				: com.yeyito.littlechemistry.content.DynamicContentCatalog.definitions()) {
			if (definition.connections() != null) names.addAll(definition.connections().traits());
		}
		return names;
	}

	/**
	 * Problems with a block's {@code trait:<id>} connection rules: each must name a trait of the shared vocabulary
	 * (built-in, coined in the world, or coined by this result) or an older block's connection trait.
	 */
	public static List<String> connectionRuleProblems(GeneratedContentSpec spec) {
		if (spec.connections() == null) return List.of();
		Map<String, DynamicTraitDefinition> known = vocabulary();
		for (DynamicTraitDefinition coined : declared(spec.components()).coined()) known.putIfAbsent(coined.name(), coined);
		return connectionRuleProblems(spec.connections().connectTo(), known, connectionTraits(spec));
	}

	static List<String> connectionRuleProblems(List<String> rules, Map<String, DynamicTraitDefinition> known,
			Set<String> connectionTraits) {
		List<String> problems = new ArrayList<>();
		for (String rule : rules) {
			if (!rule.startsWith("trait:")) continue;
			String name = rule.substring("trait:".length());
			if (known.containsKey(name) || connectionTraits.contains(name)) continue;
			problems.add("Connection rule \"trait:" + name + "\" names a trait that does not exist in this world"
					+ suggestion(name, known) + ". It matches any block with that shared trait (existing/TRAITS.md); "
					+ "coin it in this result's DynamicTraitSet if it is new");
		}
		return problems;
	}

	static Map<String, DynamicTraitDefinition> vocabulary() {
		Map<String, DynamicTraitDefinition> known = new LinkedHashMap<>();
		for (DynamicTraitDefinition definition : DynamicTraitRegistry.all()) known.put(definition.name(), definition);
		return known;
	}

	static List<String> problems(DynamicTraitSet traits, String behaviorSource, Map<String, DynamicTraitDefinition> world) {
		return problems(traits, behaviorSource, world, Set.of());
	}

	static List<String> problems(DynamicTraitSet traits, String behaviorSource, Map<String, DynamicTraitDefinition> world,
			Set<String> connectionTraits) {
		List<String> problems = new ArrayList<>();
		Map<String, DynamicTraitDefinition> known = new LinkedHashMap<>(world);
		for (DynamicTraitDefinition coined : traits.coined()) {
			DynamicTraitDefinition existing = world.get(coined.name());
			if (existing != null) {
				problems.add("Trait '" + coined.name() + "' already exists (" + describe(existing) + "); use it with "
						+ "with(\"" + coined.name() + "\", ...) instead of coining it again");
				continue;
			}
			Set<String> others = new LinkedHashSet<>(known.keySet());
			others.removeAll(coined.distinctFrom());
			String near = TraitNames.nearDuplicate(coined.name(), others);
			if (near != null) {
				problems.add("Coined trait '" + coined.name() + "' looks like the existing trait '" + near + "' ("
						+ describe(known.get(near)) + "). Reuse '" + near + "' so other inventions react to this one; "
						+ "only if it truly means something different, keep the coin and declare "
						+ "DynamicTraitDefinition.of(...).distinctFrom(\"" + near + "\")");
			}
			for (String other : coined.distinctFrom()) {
				if (!known.containsKey(other)) {
					problems.add("Coined trait '" + coined.name() + "' is distinctFrom unknown trait '" + other + "'");
				}
			}
			known.put(coined.name(), coined);
		}
		for (Map.Entry<String, String> entry : traits.values().entrySet()) {
			DynamicTraitDefinition definition = known.get(entry.getKey());
			if (definition == null) {
				problems.add(unknown(entry.getKey(), known));
				continue;
			}
			String value = entry.getValue();
			switch (definition.type()) {
				case FLAG -> {
					if (!value.isEmpty()) {
						problems.add("Trait '" + entry.getKey() + "' is a flag and takes no value (got \"" + value + "\")");
					}
				}
				case NUMBER -> {
					if (!value.isEmpty() && !isNumber(value)) {
						problems.add("Trait '" + entry.getKey() + "' takes a number (" + definition.description()
								+ "); got \"" + value + "\"");
					} else if (entry.getKey().equals("fuel") && (value.isEmpty() || Double.parseDouble(value) <= 0)) {
						problems.add("Trait 'fuel' needs its burn time in ticks, e.g. with(\"fuel\", 1600)");
					}
				}
				case TEXT -> {
				}
			}
		}
		if (behaviorSource != null) {
			Set<String> reported = new LinkedHashSet<>();
			Matcher call = CALL.matcher(behaviorSource);
			while (call.find()) {
				Matcher literal = LITERAL.matcher(arguments(behaviorSource, call.end()));
				while (literal.find()) {
					String name = literal.group(1);
					if (!DynamicTraitDefinition.NAME.matcher(name).matches() || known.containsKey(name)) continue;
					if (call.group(1).equals("set") && reported.add(name)) {
						problems.add("Behavior gives trait '" + name + "', which no invention has coined: coin it in "
								+ "this content's DynamicTraitSet (coin(name, type, description)) so later inventions "
								+ "can find it" + suggestion(name, known));
					} else if (!call.group(1).equals("set") && reported.add(name)) {
						problems.add("Behavior asks about trait '" + name + "', which does not exist in this world"
								+ suggestion(name, known) + "; existing/TRAITS.md lists every trait");
					}
				}
			}
			Matcher filter = FILTER.matcher(behaviorSource);
			while (filter.find()) {
				String name = filter.group(1);
				if (!known.containsKey(name) && !connectionTraits.contains(name) && reported.add(name)) {
					problems.add("Sensor filter \"trait:" + name + "\" names a trait that does not exist in this world"
							+ suggestion(name, known));
				}
			}
		}
		return problems;
	}

	/** Trait names a behavior source asks about or gives through DynamicTraits/Sensors calls. */
	public static Set<String> mentionedTraits(String source) {
		Set<String> names = new java.util.TreeSet<>();
		if (source == null || source.isEmpty()) return names;
		Matcher call = CALL.matcher(source);
		while (call.find()) {
			Matcher literal = LITERAL.matcher(arguments(source, call.end()));
			while (literal.find()) {
				if (DynamicTraitDefinition.NAME.matcher(literal.group(1)).matches()) names.add(literal.group(1));
			}
		}
		Matcher filter = FILTER.matcher(source);
		while (filter.find()) names.add(filter.group(1));
		return names;
	}

	/** The argument text of a call whose opening parenthesis ends just before {@code start}. */
	static String arguments(String source, int start) {
		int depth = 1;
		boolean inString = false;
		for (int index = start; index < source.length(); index++) {
			char c = source.charAt(index);
			if (inString) {
				if (c == '\\') index++;
				else if (c == '"') inString = false;
			} else if (c == '"') {
				inString = true;
			} else if (c == '(') {
				depth++;
			} else if (c == ')' && --depth == 0) {
				return source.substring(start, index);
			}
		}
		return source.substring(start, Math.min(source.length(), start + 200));
	}

	public static DynamicTraitSet declared(DynamicItemComponents components) {
		if (components == null || components.isEmpty()) return DynamicTraitSet.EMPTY;
		JsonElement element = components.json().get(DynamicTraitRegistry.COMPONENT_KEY);
		if (element == null) return DynamicTraitSet.EMPTY;
		return DynamicTraitSet.CODEC.parse(JsonOps.INSTANCE, element).result().orElse(DynamicTraitSet.EMPTY);
	}

	private static String unknown(String name, Map<String, DynamicTraitDefinition> known) {
		return "Unknown trait '" + name + "'" + suggestion(name, known) + ". Use an existing trait (existing/TRAITS.md) "
				+ "or coin a new one in the same set: coin(\"" + name + "\", DynamicTraitType.X, \"what it means\")";
	}

	private static String suggestion(String name, Map<String, DynamicTraitDefinition> known) {
		String closest = TraitNames.closest(name, known.keySet());
		return closest == null ? "" : " (did you mean '" + closest + "': " + describe(known.get(closest)) + "?)";
	}

	private static String describe(DynamicTraitDefinition definition) {
		return definition == null ? "" : definition.type().serializedName() + ", " + definition.description();
	}

	private static boolean isNumber(String value) {
		try {
			return Double.isFinite(Double.parseDouble(value));
		} catch (NumberFormatException notNumber) {
			return false;
		}
	}
}
