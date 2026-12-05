package com.yeyito.littlechemistry.ability;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A value a HUD piece shows. Syntax {@code source:argument}:
 * <ul>
 * <li>{@code meter:<m>}, {@code meter_max:<m>}, {@code meter_min:<m>}: a meter ({@code mana} or {@code other_content:mana})</li>
 * <li>{@code cooldown:<a>}: seconds until an ability is ready (bars show the fraction left)</li>
 * <li>{@code value:<n>} / {@code text:<n>}: a number or string behavior sets with {@code Abilities.setValue/setText}</li>
 * <li>{@code timer:<n>}: seconds left on a countdown behavior starts with {@code Abilities.setTimer}</li>
 * <li>{@code held:<state>}: a {@code DynamicHeldState} value of this content's stack in hand or worn</li>
 * <li>{@code item:durability|damage|max_damage|count}: this content's stack in hand or worn (durability is 0..1)</li>
 * <li>{@code player:health|max_health|food|saturation|air|armor|level|xp|x|y|z|speed|light|time}</li>
 * </ul>
 */
public record HudBinding(Source source, String argument) {
	public enum Source { METER, METER_MAX, METER_MIN, COOLDOWN, VALUE, TEXT, TIMER, HELD, ITEM, PLAYER }

	public static final Set<String> ITEM_FIELDS = Set.of("durability", "damage", "max_damage", "count");
	public static final Set<String> PLAYER_FIELDS = Set.of("health", "max_health", "food", "saturation", "air", "armor",
			"level", "xp", "x", "y", "z", "speed", "light", "time");
	static final String LOCAL = "[a-z][a-z0-9_]{0,31}";
	static final Pattern REFERENCE = Pattern.compile("(?:[a-z0-9_]{1,64}:)?" + LOCAL);
	private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]+:[a-z0-9_:]+)(?:\\|([0-3]))?}");

	private static final java.util.Map<String, HudBinding> PARSED = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<String, List<Placeholder>> TEMPLATES = new java.util.concurrent.ConcurrentHashMap<>();

	/** Parses a binding; valid results are cached, since the HUD resolves them every frame. */
	public static HudBinding parse(String text) {
		if (text == null) throw new IllegalArgumentException("A HUD binding is required");
		HudBinding cached = PARSED.get(text);
		if (cached != null) return cached;
		HudBinding parsed = parseUncached(text);
		if (PARSED.size() < 4096) PARSED.put(text, parsed);
		return parsed;
	}

	private static HudBinding parseUncached(String text) {
		int colon = text.indexOf(':');
		if (colon <= 0) throw new IllegalArgumentException("HUD binding '" + text + "' must look like source:argument");
		Source source;
		try {
			source = Source.valueOf(text.substring(0, colon).toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException unknown) {
			throw new IllegalArgumentException("HUD binding '" + text + "' has an unknown source; use meter, meter_max, "
					+ "meter_min, cooldown, value, text, timer, held, item, or player");
		}
		String argument = text.substring(colon + 1);
		boolean valid = switch (source) {
			case ITEM -> ITEM_FIELDS.contains(argument);
			case PLAYER -> PLAYER_FIELDS.contains(argument);
			case HELD -> argument.matches(LOCAL);
			default -> REFERENCE.matcher(argument).matches();
		};
		if (!valid) {
			throw new IllegalArgumentException("HUD binding '" + text + "' has an invalid argument" + switch (source) {
				case ITEM -> "; use one of " + ITEM_FIELDS;
				case PLAYER -> "; use one of " + PLAYER_FIELDS;
				default -> "; use an id like mana or other_content:mana";
			});
		}
		return new HudBinding(source, argument);
	}

	/** True for sources whose reference names a meter or ability that must exist. */
	public boolean namesMeter() {
		return source == Source.METER || source == Source.METER_MAX || source == Source.METER_MIN;
	}

	@Override
	public String toString() {
		return source.name().toLowerCase(Locale.ROOT) + ":" + argument;
	}

	/** One {@code {binding}} or {@code {binding|decimals}} placeholder in a text template. */
	public record Placeholder(int start, int end, HudBinding binding, int decimals) {
	}

	/** Parses every placeholder; literal text between them is kept by position. Malformed bindings throw. */
	public static List<Placeholder> placeholders(String template) {
		if (template == null || template.indexOf('{') < 0) return List.of();
		List<Placeholder> cached = TEMPLATES.get(template);
		if (cached != null) return cached;
		List<Placeholder> found = parsePlaceholders(template);
		if (TEMPLATES.size() < 4096) TEMPLATES.put(template, found);
		return found;
	}

	private static List<Placeholder> parsePlaceholders(String template) {
		List<Placeholder> found = new ArrayList<>();
		Matcher matcher = PLACEHOLDER.matcher(template);
		while (matcher.find()) {
			int decimals = matcher.group(2) == null ? -1 : Integer.parseInt(matcher.group(2));
			found.add(new Placeholder(matcher.start(), matcher.end(), parse(matcher.group(1)), decimals));
		}
		return List.copyOf(found);
	}

	/** Formats a number for a readout: whole numbers plainly, small fractions with one decimal, or fixed decimals. */
	public static String format(double value, int decimals) {
		if (Double.isNaN(value)) return "-";
		if (decimals >= 0) return String.format(Locale.ROOT, "%." + decimals + "f", value);
		double rounded = Math.rint(value);
		if (Math.abs(value - rounded) < 0.05 || Math.abs(value) >= 10) return Long.toString((long) rounded);
		return String.format(Locale.ROOT, "%.1f", value);
	}
}
