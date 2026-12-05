package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;
import java.util.Set;

/**
 * One built-in HUD piece. Build with a factory ({@link #bar}, {@link #gauge}, {@link #compass}, {@link #radar},
 * {@link #timer}, {@link #text}, {@link #icon}) and refine with the {@code with...} methods.
 *
 * <p>{@code bind}: a {@link HudBinding} for bars, gauges, timers and icons; a target for compasses ({@code north},
 * {@code spawn}, {@code death}, {@code point:<value prefix>} reading values {@code <prefix>_x}/{@code <prefix>_z}, or
 * {@code nearest:<filter>}); comma-separated filters for radars ({@code hostile}, {@code passive}, {@code player},
 * {@code item}, {@code any}, or an entity id such as {@code minecraft:zombie} or {@code little_chemistry:<entity content>}).
 * {@code label} is a text template with {@code {binding}} or {@code {binding|decimals}} placeholders, drawn above bars,
 * below dials, and beside timers and icons; for {@link DynamicHudKind#TEXT} it is the whole line.</p>
 *
 * <p>Colours are ARGB ({@code 0xFF3366FF}); {@code background} 0 draws none, {@code border} 0 draws none. {@code texture}
 * replaces a bar's fill (stretched over the bar, cropped to the fill) or a dial's face; {@code icon} (up to 32x32) sits
 * left of a bar, at a gauge's centre, or is the icon/timer face. {@code min}/{@code max} override the range of bindings
 * that have none of their own (values, held states); NaN keeps the binding's range. {@code range} is a radar's or
 * nearest-compass's reach in blocks. {@code when} picks the players who see it; {@code hideAtRest} hides a meter at its
 * resting bound, a ready cooldown, or a finished timer.</p>
 */
public record DynamicHudElement(DynamicHudKind kind, String bind, String label, DynamicHudAnchor anchor, int x, int y,
		int width, int height, int color, int background, int border, double min, double max, double range,
		int segments, boolean vertical, DynamicTextureSpec texture, DynamicTextureSpec icon, DynamicAbilityScope when,
		boolean hideAtRest) {
	public static final int MAX_SIZE = 200;
	public static final double MAX_RANGE = 128.0;
	public static final Set<String> RADAR_CATEGORIES = Set.of("hostile", "passive", "player", "item", "any");
	private static final int DEFAULT_BACKGROUND = 0x90000000;

	public DynamicHudElement {
		if (kind == null) throw new IllegalArgumentException("A HUD element needs a kind");
		bind = bind == null ? "" : bind.strip();
		label = label == null ? "" : label.strip();
		if (label.length() > 64) ValidationProblems.report("HUD " + kind.serializedName() + " label is over 64 characters");
		anchor = anchor == null ? DynamicHudAnchor.HOTBAR : anchor;
		when = when == null ? DynamicAbilityScope.NATURAL : when;
		if (Math.abs(x) > MAX_SIZE || Math.abs(y) > MAX_SIZE) {
			ValidationProblems.report("HUD " + kind.serializedName() + " offset must stay within -" + MAX_SIZE + ".." + MAX_SIZE);
		}
		if (width < 0 || height < 0 || width > MAX_SIZE || height > MAX_SIZE) {
			ValidationProblems.report("HUD " + kind.serializedName() + " size must be 0.." + MAX_SIZE + " (0 = default)");
		}
		boolean round = kind == DynamicHudKind.GAUGE || kind == DynamicHudKind.RADAR || kind == DynamicHudKind.TIMER
				|| kind == DynamicHudKind.COMPASS && width < 2 * Math.max(1, height);
		if (round && (width > 96 || height > 96)) {
			ValidationProblems.report("HUD " + kind.serializedName() + " dials are at most 96x96");
		}
		if (segments < 0 || segments > 32) ValidationProblems.report("HUD bar segments must be 0..32");
		if (!(range >= 0) || range > MAX_RANGE) ValidationProblems.report("HUD range must be 0.." + MAX_RANGE + " blocks");
		if (!Double.isNaN(min) && !Double.isNaN(max) && !(min < max)) {
			ValidationProblems.report("HUD " + kind.serializedName() + " range needs min < max");
		}
		if (texture != null && (texture.width() > 128 || texture.height() > 128)) {
			ValidationProblems.report("HUD texture is at most 128x128");
		}
		if (icon != null && (icon.width() > 32 || icon.height() > 32)) ValidationProblems.report("HUD icon is at most 32x32");
		try {
			validateBinding(kind, bind, label);
		} catch (IllegalArgumentException invalid) {
			ValidationProblems.report(invalid.getMessage());
		}
	}

	private static void validateBinding(DynamicHudKind kind, String bind, String label) {
		HudBinding.placeholders(label);
		switch (kind) {
			case BAR, GAUGE, TIMER -> {
				HudBinding binding = HudBinding.parse(bind);
				if (binding.source() == HudBinding.Source.TEXT) {
					throw new IllegalArgumentException("A " + kind.serializedName() + " needs a numeric binding, not text:");
				}
			}
			case ICON -> {
				if (!bind.isEmpty()) HudBinding.parse(bind);
			}
			case TEXT -> {
				if (label.isEmpty()) throw new IllegalArgumentException("A HUD text needs its line in label");
				if (!bind.isEmpty()) throw new IllegalArgumentException("A HUD text puts its bindings in label placeholders");
			}
			case COMPASS -> compassTarget(bind);
			case RADAR -> radarFilters(bind);
		}
	}

	/** Validated compass target: north, spawn, death, point:<prefix>, or nearest:<filter>. */
	public static String compassTarget(String bind) {
		if (bind.equals("north") || bind.equals("spawn") || bind.equals("death")) return bind;
		if (bind.startsWith("point:") && HudBinding.REFERENCE.matcher(bind.substring(6)).matches()) return bind;
		if (bind.startsWith("nearest:")) {
			radarFilters(bind.substring(8));
			return bind;
		}
		throw new IllegalArgumentException("Compass target '" + bind + "' must be north, spawn, death, point:<value prefix>, "
				+ "or nearest:<filter>");
	}

	/** Validated radar filters. */
	public static List<String> radarFilters(String bind) {
		List<String> filters = bind.isEmpty() ? List.of("any") : List.of(bind.split(","));
		for (String raw : filters) {
			String filter = raw.strip();
			if (RADAR_CATEGORIES.contains(filter)) continue;
			if (filter.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")) continue;
			throw new IllegalArgumentException("Radar filter '" + filter + "' must be hostile, passive, player, item, any, "
					+ "or an entity id");
		}
		return filters.stream().map(String::strip).toList();
	}

	private static DynamicHudElement of(DynamicHudKind kind, String bind) {
		return new DynamicHudElement(kind, bind, "", DynamicHudAnchor.HOTBAR, 0, 0, 0, 0, 0xFFFFFFFF, DEFAULT_BACKGROUND,
				0, Double.NaN, Double.NaN, kind == DynamicHudKind.RADAR || kind == DynamicHudKind.COMPASS ? 32 : 0, 0,
				false, null, null, DynamicAbilityScope.NATURAL, false);
	}

	public static DynamicHudElement bar(String binding) {
		return of(DynamicHudKind.BAR, binding);
	}

	public static DynamicHudElement gauge(String binding) {
		return of(DynamicHudKind.GAUGE, binding);
	}

	public static DynamicHudElement compass(String target) {
		return of(DynamicHudKind.COMPASS, target);
	}

	public static DynamicHudElement radar(double rangeBlocks, String filters) {
		return of(DynamicHudKind.RADAR, filters).withRange(rangeBlocks);
	}

	public static DynamicHudElement timer(String binding) {
		return of(DynamicHudKind.TIMER, binding).withHideAtRest(true);
	}

	public static DynamicHudElement text(String template) {
		return new DynamicHudElement(DynamicHudKind.TEXT, "", template, DynamicHudAnchor.HOTBAR, 0, 0, 0, 0, 0xFFFFFFFF, 0,
				0, Double.NaN, Double.NaN, 0, 0, false, null, null, DynamicAbilityScope.NATURAL, false);
	}

	public static DynamicHudElement icon(DynamicTextureSpec icon, String binding) {
		return of(DynamicHudKind.ICON, binding == null ? "" : binding).withIcon(icon).withBackground(0);
	}

	public DynamicHudElement at(DynamicHudAnchor value, int offsetX, int offsetY) {
		return new DynamicHudElement(kind, bind, label, value, offsetX, offsetY, width, height, color, background, border,
				min, max, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withSize(int w, int h) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, w, h, color, background, border,
				min, max, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withLabel(String value) {
		return new DynamicHudElement(kind, bind, value, anchor, x, y, width, height, color, background, border,
				min, max, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withColor(int argb) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, argb, background, border,
				min, max, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withBackground(int argb) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, argb, border,
				min, max, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withBorder(int argb) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, argb,
				min, max, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withRange(double from, double to) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				from, to, range, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withRange(double blocks) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, blocks, segments, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withSegments(int count) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, range, count, vertical, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withVertical(boolean value) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, range, segments, value, texture, icon, when, hideAtRest);
	}

	public DynamicHudElement withTexture(DynamicTextureSpec value) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, range, segments, vertical, value, icon, when, hideAtRest);
	}

	public DynamicHudElement withIcon(DynamicTextureSpec value) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, range, segments, vertical, texture, value, when, hideAtRest);
	}

	public DynamicHudElement withWhen(DynamicAbilityScope value) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, range, segments, vertical, texture, icon, value, hideAtRest);
	}

	public DynamicHudElement withHideAtRest(boolean value) {
		return new DynamicHudElement(kind, bind, label, anchor, x, y, width, height, color, background, border,
				min, max, range, segments, vertical, texture, icon, when, value);
	}

	/** Drawn width of the body (bar, dial...), excluding label lines. */
	public int bodyWidth() {
		if (width > 0) return width;
		if (kind == DynamicHudKind.BAR && vertical) return 5;
		return kind.defaultWidth();
	}

	public int bodyHeight() {
		if (height > 0) return height;
		if (kind == DynamicHudKind.BAR && vertical) return 32;
		return kind.defaultHeight();
	}

	/** The parsed numeric binding (bars, gauges, timers, icons with one), else null. */
	public HudBinding binding() {
		return switch (kind) {
			case BAR, GAUGE, TIMER -> HudBinding.parse(bind);
			case ICON -> bind.isEmpty() ? null : HudBinding.parse(bind);
			default -> null;
		};
	}
}
