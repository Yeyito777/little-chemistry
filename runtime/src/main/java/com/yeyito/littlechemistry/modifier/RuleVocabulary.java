package com.yeyito.littlechemistry.modifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The words modifier and effect rules are written in: condition types ("when") and action types ("then"), each with
 * typed, range-checked arguments and a plain-English summary. Pure data, so specs validate without a running game;
 * {@link RuleExecutors} runs them. Hosts may add their own action and condition types
 * ({@link #registerAction}, {@link #registerCondition}) before content uses them.
 */
public final class RuleVocabulary {
	public enum Kind { NUMBER, INT, BOOL, ID, ID_OR_TAG, CHOICE, TEXT }

	/** One argument: its kind, whether required, numeric range or choices, and default. */
	public record Arg(String name, Kind kind, boolean required, double min, double max, List<String> choices,
			String fallback, String doc) {
		public Arg {
			choices = choices == null ? List.of() : List.copyOf(choices);
		}
	}

	/** One condition or action type. */
	public record Type(String name, List<Arg> args, String doc, Function<RuleArgs, String> summary) {
		public Type {
			args = List.copyOf(args);
		}

		public Arg arg(String name) {
			for (Arg arg : args) if (arg.name().equals(name)) return arg;
			return null;
		}
	}

	private static final Pattern TYPE_NAME = Pattern.compile("[a-z][a-z0-9_]{0,31}");
	private static final Pattern ID = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_./-]+");
	public static final int MAX_TEXT = 64;
	private static final Map<String, Type> CONDITIONS = new LinkedHashMap<>();
	private static final Map<String, Type> ACTIONS = new LinkedHashMap<>();

	private RuleVocabulary() {
	}

	// ---- argument helpers -------------------------------------------------------------------------------------------

	static Arg number(String name, double min, double max, String fallback, String doc) {
		return new Arg(name, Kind.NUMBER, fallback == null, min, max, null, fallback, doc);
	}

	static Arg integer(String name, int min, int max, String fallback, String doc) {
		return new Arg(name, Kind.INT, fallback == null, min, max, null, fallback, doc);
	}

	static Arg bool(String name, String fallback, String doc) {
		return new Arg(name, Kind.BOOL, fallback == null, 0, 0, null, fallback, doc);
	}

	static Arg id(String name, String doc) {
		return new Arg(name, Kind.ID, true, 0, 0, null, null, doc);
	}

	static Arg idOrTag(String name, String fallback, String doc) {
		return new Arg(name, Kind.ID_OR_TAG, fallback == null, 0, 0, null, fallback, doc);
	}

	static Arg choice(String name, String fallback, String doc, String... choices) {
		return new Arg(name, Kind.CHOICE, fallback == null, 0, 0, List.of(choices), fallback, doc);
	}

	static Arg text(String name, String fallback, String doc) {
		return new Arg(name, Kind.TEXT, fallback == null, 0, 0, null, fallback, doc);
	}

	/** Who an action lands on: the bearer, the trigger's other party, or everyone matching {@code who} nearby. */
	static List<Arg> target(String fallback) {
		return List.of(
				choice("on", fallback, "self = the bearer, other = the trigger's other party, nearby = around the bearer",
						"self", "other", "nearby"),
				number("radius", 1, 16, "4", "nearby: radius in blocks"),
				choice("who", "any", "nearby: which entities (never the bearer)", "any", "players", "mobs", "hostile",
						"same_kind"));
	}

	private static List<Arg> join(List<Arg> first, Arg... rest) {
		List<Arg> all = new ArrayList<>(first);
		all.addAll(List.of(rest));
		return all;
	}

	private static String where(RuleArgs args) {
		return switch (args.text("on")) {
			case "self" -> "the bearer";
			case "other" -> "the other";
			default -> switch (args.text("who")) {
				case "players" -> "players";
				case "mobs" -> "mobs";
				case "hostile" -> "hostile mobs";
				case "same_kind" -> "its kind";
				default -> "everything";
			} + " within " + fmt(args.number("radius"));
		};
	}

	private static String amount(RuleArgs args) {
		double amount = args.number("amount");
		return switch (args.text("of")) {
			case "damage" -> pct(amount) + " of the damage";
			case "max_health" -> pct(amount) + " of max health";
			case "health" -> pct(amount) + " of health";
			case "missing_health" -> pct(amount) + " of missing health";
			default -> hearts(amount);
		};
	}

	static String fmt(double value) {
		if (value == Math.rint(value)) return Long.toString((long) value);
		return String.format(Locale.ROOT, "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	static String pct(double fraction) {
		return fmt(fraction * 100) + "%";
	}

	static String seconds(double seconds) {
		return fmt(seconds) + "s";
	}

	static String hearts(double health) {
		double hearts = health / 2;
		return fmt(hearts) + (hearts == 1 ? " heart" : " hearts");
	}

	static String bare(String id) {
		if (id == null) return "";
		String value = id.startsWith("#") ? id.substring(1) : id;
		int colon = value.indexOf(':');
		return (colon >= 0 ? value.substring(colon + 1) : value).replace('_', ' ').replace('/', ' ');
	}

	// ---- built-in vocabulary ----------------------------------------------------------------------------------------

	static {
		condition(new Type("time", List.of(choice("is", null, "day or night", "day", "night")),
				"Overworld-style day or night (realms without a sky clock count as night).",
				args -> "at " + args.text("is")));
		condition(new Type("weather", List.of(choice("is", null, "the bearer's weather", "clear", "rain", "thunder")),
				"Weather at the bearer (rain counts thunder too).", args -> "in " + args.text("is")));
		condition(new Type("dimension", List.of(id("id", "dimension id, e.g. minecraft:the_nether or a realm id")),
				"The bearer is in this dimension.", args -> "in " + bare(args.text("id"))));
		condition(new Type("moon", List.of(choice("is", null, "moon phase", "full", "new", "waxing", "waning")),
				"The moon phase (only meaningful at night).", args -> "under a " + args.text("is") + " moon"));
		condition(new Type("light", List.of(number("below", 0, 16, "16", "light level below"),
				number("above", -1, 15, "-1", "light level above")),
				"Raw light level at the bearer.", args -> args.number("below") < 16
						? "in light below " + fmt(args.number("below")) : "in light above " + fmt(args.number("above"))));
		condition(new Type("state", List.of(choice("is", null, "the bearer's state", "in_water", "underwater",
				"on_fire", "on_ground", "airborne", "sneaking", "sprinting", "aggressive"),
				bool("not", "false", "invert")),
				"Bearer state; aggressive = a mob with an attack target.",
				args -> (args.bool("not") ? "unless " : "while ") + args.text("is").replace('_', ' ')));
		condition(new Type("health", List.of(choice("of", "self", "whose health", "self", "other"),
				number("below", 0, 1.01, "1.01", "fraction of max health below"),
				number("above", -1, 1, "-1", "fraction of max health above")),
				"Health as a fraction of max health.", args -> (args.text("of").equals("other") ? "the other's" : "its")
						+ " health " + (args.number("below") <= 1 ? "below " + pct(args.number("below"))
						: "above " + pct(args.number("above")))));
		condition(new Type("chance", List.of(number("p", 0.001, 1, null, "probability 0-1")),
				"Random chance each time.", args -> pct(args.number("p")) + " of the time"));
		condition(new Type("cooldown", List.of(number("seconds", 0.05, 3600, null, "seconds between runs")),
				"At most once per this many seconds per bearer (place it last: it starts when the rule runs).",
				args -> "at most every " + seconds(args.number("seconds"))));
		condition(new Type("target", List.of(idOrTag("is", null, "entity type id or #tag of the other party, e.g. "
						+ "#minecraft:undead, minecraft:player"),
				bool("not", "false", "invert")),
				"The trigger's other party is (not) this entity type or in this tag.",
				args -> (args.bool("not") ? "unless the other is " : "against ") + bare(args.text("is"))));
		condition(new Type("damage", List.of(idOrTag("is", null, "damage type id or #tag, e.g. #minecraft:is_fire, "
						+ "#minecraft:is_projectile, minecraft:fall"),
				bool("not", "false", "invert")),
				"Hit/hurt triggers: the damage is (not) of this type or tag.",
				args -> (args.bool("not") ? "unless the damage is " : "from ") + bare(args.text("is"))));
		condition(new Type("has_effect", List.of(id("id", "effect id (vanilla full id or an invented effect id)"),
				choice("of", "self", "whose effects", "self", "other"), bool("not", "false", "invert")),
				"Self or other has (or lacks) this status effect.",
				args -> (args.bool("not") ? "without " : "with ") + bare(args.text("id"))));
		condition(new Type("has_modifier", List.of(id("id", "modifier id"),
				choice("of", "self", "whose modifiers", "self", "other"), bool("not", "false", "invert")),
				"Self or other carries (or lacks) this modifier.",
				args -> (args.bool("not") ? "without " : "with ") + bare(args.text("id"))));
		condition(new Type("height", List.of(number("below", -2048, 4096, "4096", "y below"),
				number("above", -4096, 2048, "-4096", "y above")),
				"The bearer's y position.", args -> args.number("below") < 4096
						? "below y " + fmt(args.number("below")) : "above y " + fmt(args.number("above"))));
		condition(new Type("biome", List.of(idOrTag("is", null, "biome id or #tag, e.g. #minecraft:is_ocean")),
				"The bearer stands in this biome or biome tag.", args -> "in " + bare(args.text("is"))));

		action(new Type("effect", join(target("self"), id("id", "effect id: vanilla full id (minecraft:speed) or an "
						+ "invented effect's id"),
				number("seconds", 0, 3600, "5", "duration (instant effects ignore it)"),
				integer("level", 1, 10, "1", "effect level (I = 1)")),
				"Gives a status effect.", args -> "gives " + where(args) + " " + bare(args.text("id")) + " "
						+ roman(args.integer("level")) + " for " + seconds(args.number("seconds"))));
		action(new Type("damage", join(target("other"), number("amount", 0, 1000, null, "health points (2 = 1 heart) "
						+ "or a fraction with 'of'"),
				choice("of", "flat", "amount basis", "flat", "damage", "max_health", "health", "missing_health"),
				choice("type", "magic", "damage type", "magic", "generic", "fire", "freeze", "lightning", "thorns",
						"wither", "sonic")),
				"Hurts. Scales with stacks.", args -> "deals " + amount(args) + " " + args.text("type")
						+ " damage to " + where(args)));
		action(new Type("heal", join(target("self"), number("amount", 0, 1000, null, "health points or a fraction "
						+ "with 'of'"),
				choice("of", "flat", "amount basis", "flat", "damage", "max_health", "health", "missing_health")),
				"Heals. Scales with stacks.", args -> "heals " + where(args) + " by " + amount(args)));
		action(new Type("ignite", join(target("other"), number("seconds", 0.05, 60, "4", "burn time")),
				"Sets on fire.", args -> "sets " + where(args) + " on fire for " + seconds(args.number("seconds"))));
		action(new Type("freeze", join(target("other"), number("seconds", 0.05, 30, "2", "frozen time")),
				"Freezes in place (frost overlay, can't move or jump).",
				args -> "freezes " + where(args) + " for " + seconds(args.number("seconds"))));
		action(new Type("knockback", join(target("other"), number("strength", 0.1, 5, "1", "horizontal push"),
				number("lift", 0, 3, "0.3", "upward push")),
				"Pushes away from the bearer (on self: backwards).",
				args -> "knocks back " + where(args) + " (" + fmt(args.number("strength")) + ")"));
		action(new Type("pull", join(target("nearby"), number("strength", 0.1, 3, "0.6", "pull speed")),
				"Pulls toward the bearer.", args -> "pulls " + where(args) + " in"));
		action(new Type("launch", join(target("self"), number("strength", 0.1, 4, "1", "upward speed")),
				"Throws straight up.", args -> "launches " + where(args) + " upward"));
		action(new Type("explode", List.of(number("power", 0.5, 6, "2", "creeper 3, TNT 4"),
				bool("fire", "false", "leaves fire"), bool("breaks_blocks", "false", "breaks blocks (default: no)")),
				"An explosion at the bearer (it is not hurt by its own blast).",
				args -> "explodes (power " + fmt(args.number("power")) + (args.bool("fire") ? ", fiery" : "") + ")"));
		action(new Type("lightning", List.of(choice("on", "other", "where", "self", "other"),
				bool("harmless", "false", "visual only")),
				"Calls lightning on the bearer or the other.",
				args -> "calls lightning on " + (args.text("on").equals("self") ? "the bearer" : "the other")));
		action(new Type("spawn", List.of(id("entity", "entity type id, e.g. minecraft:silverfish"),
				integer("count", 1, 8, "1", "how many")),
				"Spawns entities at the bearer.",
				args -> "spawns " + args.integer("count") + " " + bare(args.text("entity"))));
		action(new Type("copy", List.of(integer("count", 1, 4, "1", "copies"),
				number("health", 0.05, 1, "0.5", "fraction of health both keep")),
				"Splits off copies of the bearer (mobs only; copies carry no modifiers and never copy again).",
				args -> "splits into " + (args.integer("count") + 1) + ", sharing its health"));
		action(new Type("drop", List.of(id("item", "item id"), integer("count", 1, 64, "1", "how many")),
				"Drops items at the bearer.", args -> "drops " + args.integer("count") + " " + bare(args.text("item"))));
		action(new Type("trail_block", List.of(id("block", "block id placed where the bearer stands"),
				number("seconds", 1, 600, "10", "how long before it reverts")),
				"Leaves a temporary block in air or replaceable spots under/at the bearer's feet; it reverts.",
				args -> "leaves " + bare(args.text("block")) + " behind for " + seconds(args.number("seconds"))));
		action(new Type("trail_cloud", List.of(id("effect", "effect the puddle gives"),
				number("seconds", 0.5, 120, "3", "effect duration"), integer("level", 1, 10, "1", "effect level"),
				number("radius", 0.5, 4, "1", "puddle radius"), number("lifetime", 1, 60, "6", "puddle seconds"),
				text("color", "", "RRGGBB puddle colour (default: the effect's)")),
				"Leaves a lingering puddle at the bearer that gives an effect to others who step in it.",
				args -> "leaves puddles of " + bare(args.text("effect")) + " (" + seconds(args.number("lifetime")) + ")"));
		action(new Type("shield", List.of(number("seconds", 0.05, 60, null, "how long all damage is blocked")),
				"Blocks all incoming damage for a while.", args -> "is shielded for " + seconds(args.number("seconds"))));
		action(new Type("add_modifier", join(target("other"), id("id", "modifier id"),
				integer("stacks", 1, 16, "1", "stacks"), number("seconds", 0, 86400, "0", "0 = permanent")),
				"Puts a modifier on an entity.", args -> "makes " + where(args) + " " + bare(args.text("id"))
						+ (args.number("seconds") > 0 ? " for " + seconds(args.number("seconds")) : "")));
		action(new Type("remove_modifiers", join(target("self"), text("id", "", "one modifier id, or empty"),
				choice("polarity", "all", "which polarity when id is empty", "all", "buff", "quirk", "curse")),
				"Strips modifiers from an entity.", args -> "strips " + (args.text("id").isEmpty()
						? (args.text("polarity").equals("all") ? "all" : args.text("polarity")) + " modifiers"
						: bare(args.text("id"))) + " from " + where(args)));
		action(new Type("teleport", List.of(choice("on", "self", "who", "self", "other"),
				number("radius", 2, 32, "8", "random distance")),
				"Random teleport, like an enderman.", args -> "teleports " + (args.text("on").equals("self")
						? "the bearer" : "the other") + " up to " + fmt(args.number("radius")) + " blocks"));
		action(new Type("particles", List.of(id("particle", "vanilla particle, e.g. minecraft:flame"),
				integer("count", 1, 64, "8", "how many"), choice("on", "self", "where", "self", "other")),
				"Shows particles.", args -> "shows " + bare(args.text("particle")) + " particles"));
		action(new Type("sound", List.of(id("sound", "sound event id, e.g. minecraft:entity.blaze.shoot"),
				number("volume", 0.1, 4, "1", "volume"), number("pitch", 0.5, 2, "1", "pitch")),
				"Plays a sound at the bearer.", args -> "plays " + bare(args.text("sound"))));
		action(new Type("break_item", List.of(),
				"Item modifiers only: destroys the stack carrying the modifier (Fragile, Temporal).",
				args -> "the item breaks"));
		action(new Type("use_item", List.of(),
				"Item modifiers only: the carried stack is used as if right-clicked by its holder (Volatile).",
				args -> "the item fires itself"));
		action(new Type("behavior", List.of(text("key", null, "passed to the escape-hatch handler")),
				"Escape hatch: runs ModifierBehavior.modifierAction(context, key) on the content that owns the "
						+ "modifier or effect, or a host's handler.", args -> "does something special (" + args.text("key") + ")"));
	}

	static String roman(int level) {
		return switch (level) {
			case 1 -> "I";
			case 2 -> "II";
			case 3 -> "III";
			case 4 -> "IV";
			case 5 -> "V";
			default -> Integer.toString(level);
		};
	}

	public static synchronized void registerCondition(Type type) {
		condition(type);
	}

	public static synchronized void registerAction(Type type) {
		action(type);
	}

	private static void condition(Type type) {
		requireNew(type, CONDITIONS);
		CONDITIONS.put(type.name(), type);
	}

	private static void action(Type type) {
		requireNew(type, ACTIONS);
		ACTIONS.put(type.name(), type);
	}

	private static void requireNew(Type type, Map<String, Type> into) {
		if (!TYPE_NAME.matcher(type.name()).matches()) throw new IllegalArgumentException("Bad rule type name " + type.name());
		if (into.containsKey(type.name())) throw new IllegalArgumentException("Rule type " + type.name() + " exists");
	}

	public static synchronized Type condition(String name) {
		return CONDITIONS.get(name);
	}

	public static synchronized Type action(String name) {
		return ACTIONS.get(name);
	}

	public static synchronized Collection<Type> conditions() {
		return List.copyOf(CONDITIONS.values());
	}

	public static synchronized Collection<Type> actions() {
		return List.copyOf(ACTIONS.values());
	}

	/** Checks {@code args} against {@code type}; returns them normalized (stripped, defaults left implicit). */
	static Map<String, String> check(String subject, Type type, Map<String, String> args) {
		Map<String, String> result = new LinkedHashMap<>();
		Map<String, String> given = args == null ? Map.of() : args;
		for (String name : given.keySet()) {
			if (type.arg(name) == null) {
				throw new IllegalArgumentException(subject + " '" + type.name() + "' has no argument '" + name
						+ "' (it takes " + names(type) + ")");
			}
		}
		for (Arg arg : type.args()) {
			String value = given.get(arg.name());
			if (value == null) {
				if (arg.required()) throw new IllegalArgumentException(subject + " '" + type.name() + "' needs '" + arg.name()
						+ "' (" + arg.doc() + ")");
				continue;
			}
			value = value.strip();
			String where = subject + " '" + type.name() + "' argument '" + arg.name() + "'";
			switch (arg.kind()) {
				case NUMBER, INT -> {
					double number;
					try {
						number = Double.parseDouble(value);
					} catch (NumberFormatException bad) {
						throw new IllegalArgumentException(where + " must be a number: " + value);
					}
					if (!Double.isFinite(number) || number < arg.min() || number > arg.max()) {
						throw new IllegalArgumentException(where + " must be within " + fmt(arg.min()) + ".."
								+ fmt(arg.max()) + ": " + value);
					}
					if (arg.kind() == Kind.INT && number != Math.rint(number)) {
						throw new IllegalArgumentException(where + " must be a whole number: " + value);
					}
				}
				case BOOL -> {
					if (!value.equals("true") && !value.equals("false")) {
						throw new IllegalArgumentException(where + " must be true or false: " + value);
					}
				}
				case ID -> {
					if (!ID.matcher(value).matches()) throw new IllegalArgumentException(where + " must be an id: " + value);
				}
				case ID_OR_TAG -> {
					String bare = value.startsWith("#") ? value.substring(1) : value;
					if (!ID.matcher(bare).matches()) {
						throw new IllegalArgumentException(where + " must be an id or #tag: " + value);
					}
				}
				case CHOICE -> {
					if (!arg.choices().contains(value)) {
						throw new IllegalArgumentException(where + " must be one of " + arg.choices() + ": " + value);
					}
				}
				case TEXT -> {
					if (value.length() > MAX_TEXT) throw new IllegalArgumentException(where + " is longer than " + MAX_TEXT);
				}
			}
			result.put(arg.name(), value);
		}
		return result;
	}

	private static String names(Type type) {
		List<String> names = new ArrayList<>();
		for (Arg arg : type.args()) names.add(arg.name());
		return String.join(", ", names);
	}

	/** Markdown reference of every condition and action, for the AI's contract. */
	public static String reference() {
		StringBuilder text = new StringBuilder();
		text.append("Conditions (`when`, all must hold):\n");
		for (Type type : conditions()) append(text, type);
		text.append("\nActions (`then`, in order):\n");
		for (Type type : actions()) append(text, type);
		return text.toString();
	}

	private static void append(StringBuilder text, Type type) {
		text.append("- `").append(type.name()).append("`");
		List<String> args = new ArrayList<>();
		for (Arg arg : type.args()) {
			StringBuilder one = new StringBuilder(arg.name());
			if (arg.kind() == Kind.CHOICE) one.append("=").append(String.join("|", arg.choices()));
			else if (arg.kind() == Kind.NUMBER || arg.kind() == Kind.INT) {
				one.append(" ").append(fmt(arg.min())).append("..").append(fmt(arg.max()));
			} else one.append(" (").append(arg.kind().name().toLowerCase(Locale.ROOT)).append(")");
			if (arg.fallback() != null && !arg.fallback().isEmpty()) one.append(" [").append(arg.fallback()).append("]");
			args.add(one.toString());
		}
		if (!args.isEmpty()) text.append(" (").append(String.join(", ", args)).append(")");
		text.append(": ").append(type.doc()).append("\n");
	}
}
