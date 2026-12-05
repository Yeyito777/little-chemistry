package com.yeyito.littlechemistry.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A value a screen widget or world display shows, {@code source:argument}:
 * <ul>
 * <li>{@code state:<key>}: the host's persistent state (the block's {@code DynamicBlockState}, the entity's
 * {@code DynamicEntityState}, the item stack's {@code DynamicHeldState}; for a screen opened on the player, their own
 * per-content values)</li>
 * <li>{@code channel:<id>}: a workstation UI state channel</li>
 * <li>{@code meter:<m>}, {@code meter_max:<m>}, {@code meter_min:<m>}, {@code value:<n>}, {@code text:<n>},
 * {@code timer:<n>}, {@code cooldown:<a>}: ability meters and HUD values of the viewing player</li>
 * <li>{@code player:health|max_health|food|saturation|air|armor|level|xp|x|y|z}: the viewing player</li>
 * <li>{@code world:time|day|raining|thundering}: the host's world (time is 0-23999)</li>
 * <li>{@code host:x|y|z|redstone|health|max_health}: the block or entity carrying the screen or display</li>
 * </ul>
 */
public record ScreenBinding(Source source, String argument) {
	public enum Source { STATE, CHANNEL, METER, METER_MAX, METER_MIN, VALUE, TEXT, TIMER, COOLDOWN, PLAYER, WORLD, HOST }

	public static final Set<String> PLAYER_FIELDS = Set.of("health", "max_health", "food", "saturation", "air", "armor",
			"level", "xp", "x", "y", "z");
	public static final Set<String> WORLD_FIELDS = Set.of("time", "day", "raining", "thundering");
	public static final Set<String> HOST_FIELDS = Set.of("x", "y", "z", "redstone", "health", "max_health");
	static final String KEY = "[a-z][a-z0-9_]{0,47}";
	static final String REFERENCE = "(?:[a-z0-9_]{1,64}:)?[a-z][a-z0-9_]{0,31}";
	private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]+:[a-z0-9_:]+)(?:\\|([0-3]))?}");
	private static final Map<String, ScreenBinding> PARSED = new ConcurrentHashMap<>();
	private static final Map<String, List<Placeholder>> TEMPLATES = new ConcurrentHashMap<>();

	/** One {@code {binding}} or {@code {binding|decimals}} placeholder of a text template. */
	public record Placeholder(int start, int end, String binding, int decimals) {
	}

	public static ScreenBinding parse(String text) {
		if (text == null) throw new IllegalArgumentException("A binding is required");
		ScreenBinding cached = PARSED.get(text);
		if (cached != null) return cached;
		ScreenBinding parsed = parseUncached(text);
		if (PARSED.size() < 4096) PARSED.put(text, parsed);
		return parsed;
	}

	private static ScreenBinding parseUncached(String text) {
		int colon = text.indexOf(':');
		if (colon <= 0) throw new IllegalArgumentException("binding '" + text + "' must look like source:argument");
		Source source;
		try {
			source = Source.valueOf(text.substring(0, colon).toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException unknown) {
			throw new IllegalArgumentException("binding '" + text + "' has an unknown source; use state, channel, meter, "
					+ "meter_max, meter_min, value, text, timer, cooldown, player, world, or host");
		}
		String argument = text.substring(colon + 1);
		boolean valid = switch (source) {
			case STATE -> argument.matches(KEY);
			case CHANNEL -> argument.matches(DynamicWidget.ID);
			case PLAYER -> PLAYER_FIELDS.contains(argument);
			case WORLD -> WORLD_FIELDS.contains(argument);
			case HOST -> HOST_FIELDS.contains(argument);
			default -> argument.matches(REFERENCE);
		};
		if (!valid) {
			throw new IllegalArgumentException("binding '" + text + "' has an invalid argument" + switch (source) {
				case STATE -> "; use a key like power";
				case PLAYER -> "; use one of " + PLAYER_FIELDS;
				case WORLD -> "; use one of " + WORLD_FIELDS;
				case HOST -> "; use one of " + HOST_FIELDS;
				default -> "; use an id like mana or other_content:mana";
			});
		}
		return new ScreenBinding(source, argument);
	}

	/** Sliders, toggles, and text fields may write these. */
	public boolean writable() {
		return source == Source.STATE || source == Source.CHANNEL || source == Source.VALUE || source == Source.TEXT
				|| source == Source.METER;
	}

	/** Sources that read strings rather than numbers. */
	public boolean textual() {
		return source == Source.TEXT || source == Source.STATE;
	}

	public static List<Placeholder> placeholders(String template) {
		if (template == null || template.indexOf('{') < 0) return List.of();
		List<Placeholder> cached = TEMPLATES.get(template);
		if (cached != null) return cached;
		List<Placeholder> found = new ArrayList<>();
		Matcher matcher = PLACEHOLDER.matcher(template);
		while (matcher.find()) {
			parse(matcher.group(1));
			int decimals = matcher.group(2) == null ? -1 : Integer.parseInt(matcher.group(2));
			found.add(new Placeholder(matcher.start(), matcher.end(), matcher.group(1), decimals));
		}
		List<Placeholder> result = List.copyOf(found);
		if (TEMPLATES.size() < 4096) TEMPLATES.put(template, result);
		return result;
	}

	/** Expands a template's placeholders through {@code values}, which answers raw binding strings. */
	public static String expand(String template, java.util.function.Function<String, String> values) {
		if (template == null) return "";
		List<Placeholder> placeholders;
		try {
			placeholders = placeholders(template);
		} catch (IllegalArgumentException invalid) {
			return template;
		}
		if (placeholders.isEmpty()) return template;
		StringBuilder text = new StringBuilder(template.length() + 16);
		int at = 0;
		for (Placeholder placeholder : placeholders) {
			text.append(template, at, placeholder.start());
			String raw = values.apply(placeholder.binding());
			text.append(placeholder.decimals() >= 0 ? format(number(raw), placeholder.decimals()) : display(raw));
			at = placeholder.end();
		}
		return text.append(template, at, template.length()).toString();
	}

	/** A raw value as shown in text: numbers formatted, strings as they are. */
	public static String display(String raw) {
		if (raw == null) return "-";
		double value = number(raw);
		return Double.isNaN(value) ? raw : format(value, -1);
	}

	/** The raw value as a number; true/false are 1/0, anything else NaN. */
	public static double number(String raw) {
		if (raw == null || raw.isEmpty()) return Double.NaN;
		if (raw.equalsIgnoreCase("true")) return 1;
		if (raw.equalsIgnoreCase("false")) return 0;
		char first = raw.charAt(0);
		if (!(first == '-' || first == '.' || Character.isDigit(first))) return Double.NaN;
		try {
			double value = Double.parseDouble(raw);
			return Double.isFinite(value) ? value : Double.NaN;
		} catch (NumberFormatException ignored) {
			return Double.NaN;
		}
	}

	/** Non-zero numbers and non-empty strings other than "false" and "0" are true. */
	public static boolean truthy(String raw) {
		if (raw == null || raw.isEmpty()) return false;
		double value = number(raw);
		return Double.isNaN(value) ? !raw.equalsIgnoreCase("false") : value != 0;
	}

	public static String format(double value, int decimals) {
		if (Double.isNaN(value)) return "-";
		if (decimals >= 0) return String.format(Locale.ROOT, "%." + decimals + "f", value);
		double rounded = Math.rint(value);
		if (Math.abs(value - rounded) < 0.05 || Math.abs(value) >= 10) return Long.toString((long) rounded);
		return String.format(Locale.ROOT, "%.1f", value);
	}

	/** Encodes a number for the raw value channel (whole numbers without a decimal point). */
	public static String raw(double value) {
		if (Double.isNaN(value)) return "";
		if (value == Math.rint(value) && Math.abs(value) < 1.0E15) return Long.toString((long) value);
		return Double.toString(value);
	}

	@Override
	public String toString() {
		return source.name().toLowerCase(Locale.ROOT) + ":" + argument;
	}
}
