package com.yeyito.littlechemistry.screen;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One declarative piece of a generated screen (and of a workstation screen). Positions are GUI pixels from the screen's
 * top-left corner. Build with the static factories and refine with the {@code with*} methods; every value is checked
 * here, so {@code verify} reports a bad widget with its id and the reason.
 *
 * <p>Values come from bindings ({@code state:power}, {@code channel:heat}, {@code meter:mana}, ...; see
 * {@link ScreenBinding}) that the server resolves and syncs while the screen is open. Text is a template:
 * {@code "Core {state:temp|1} C"}. Sliders, toggles, and text fields write their binding on the server without code;
 * buttons, list rows, and every change also reach {@code ScreenBehavior.screenAction} when the behavior implements it.</p>
 */
public record DynamicWidget(
		Kind kind,
		String id,
		int x,
		int y,
		int width,
		int height,
		String text,
		String binding,
		String when,
		String enabledWhen,
		int color,
		int background,
		int border,
		String texture,
		List<String> frames,
		int frameTicks,
		double min,
		double max,
		double step,
		int slot,
		int scale,
		Align align,
		Direction direction,
		boolean shadow,
		String tab,
		String tooltip,
		List<String> options,
		int slice,
		Gauge gauge,
		int segments,
		boolean hold,
		Animation animation,
		boolean ellipsis,
		String sample
) {
	public enum Kind {
		PANEL, LABEL, BUTTON, SLIDER, TOGGLE, TEXT_FIELD, SLOT, PROGRESS, IMAGE, LIST, TABS, ITEM;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Kind parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown widget kind '" + value + "'");
			}
		}

		/** Widgets the player acts on: they need an id and reach the behavior callback. */
		public boolean interactive() {
			return this == BUTTON || this == SLIDER || this == TOGGLE || this == TEXT_FIELD || this == LIST || this == TABS;
		}
	}

	public enum Align {
		LEFT, CENTER, RIGHT;

		public static Align parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown text alignment '" + value + "'");
			}
		}
	}

	public enum Direction {
		LEFT_TO_RIGHT, RIGHT_TO_LEFT, BOTTOM_TO_TOP, TOP_TO_BOTTOM;

		public static Direction parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown progress direction '" + value + "'");
			}
		}
	}

	/** How a progress widget shows its value. */
	public enum Gauge {
		/** A bar filling in {@code direction} (the default). */
		BAR,
		/** A full circle filling clockwise from the top. */
		RING,
		/** A 270-degree arc, open at the bottom, filling clockwise (a speedometer). */
		ARC,
		/** The arc's track with a needle pointing at the value. */
		DIAL,
		/** Separate cells in {@code direction} that light up one by one ({@code segments} of them). */
		SEGMENTS;

		public static Gauge parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown gauge '" + value + "'; use bar, ring, arc, dial, or segments");
			}
		}
	}

	/** Motion that needs no code. */
	public enum Animation {
		NONE,
		/** Breathes in and out (brightness), e.g. a warning light; combine with {@code when}. */
		PULSE,
		/** Scrolls the widget's texture sideways (belts, flowing liquid); faster with fewer frameTicks. */
		SCROLL_X,
		/** Scrolls the widget's texture upward (bubbles, rising heat). */
		SCROLL_Y;

		public static Animation parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown animation '" + value + "'; use none, pulse, scroll_x, or scroll_y");
			}
		}
	}

	public static final int MAX_TEXT = 1_024;
	public static final int MAX_SLICE = 64;
	public static final int MAX_SEGMENTS = 32;
	public static final int MAX_FIELD_LENGTH = 256;
	public static final int MAX_OPTIONS = 8;
	public static final int MAX_FRAMES = 16;
	static final String ID = "[a-z][a-z0-9_]{0,31}";
	private static final Set<Kind> NEEDS_BINDING = Set.of(Kind.SLIDER, Kind.TOGGLE, Kind.TEXT_FIELD, Kind.PROGRESS,
			Kind.LIST);

	public DynamicWidget {
		if (kind == null) throw new IllegalArgumentException("A widget kind is required");
		String where = "Widget " + (id == null ? kind.serializedName() + " at " + x + "," + y : "'" + id + "'");
		if (id != null && !id.matches(ID)) throw new IllegalArgumentException(where + " has an invalid id; use " + ID);
		if (kind.interactive() && id == null) throw new IllegalArgumentException(where + " needs an id");
		if (x < 0 || y < 0) throw new IllegalArgumentException(where + " has negative coordinates");
		if (width < 0 || height < 0 || width > 512 || height > 512) {
			throw new IllegalArgumentException(where + " has an invalid size");
		}
		text = optionalText(text, where + " text", MAX_TEXT);
		tooltip = optionalText(tooltip, where + " tooltip", 256);
		binding = checkBinding(binding, where + " binding");
		when = checkBinding(when, where + " when");
		enabledWhen = checkBinding(enabledWhen, where + " enabledWhen");
		if (NEEDS_BINDING.contains(kind) && binding == null) {
			throw new IllegalArgumentException(where + " needs a binding (for example state:power)");
		}
		if ((kind == Kind.SLIDER || kind == Kind.TOGGLE || kind == Kind.TEXT_FIELD)
				&& !ScreenBinding.parse(binding).writable()) {
			throw new IllegalArgumentException(where + " must bind a writable value: state:, channel:, value:, text:, "
					+ "or meter:");
		}
		if (texture != null && !texture.matches(ID)) {
			throw new IllegalArgumentException(where + " texture must be a texture id declared with .texture(id, ...)");
		}
		frames = frames == null ? List.of() : List.copyOf(frames);
		if (frames.size() > MAX_FRAMES) throw new IllegalArgumentException(where + " has more than " + MAX_FRAMES + " frames");
		for (String frame : frames) {
			if (frame == null || !frame.matches(ID)) throw new IllegalArgumentException(where + " has an invalid frame id");
		}
		if (frameTicks < 0 || frameTicks > 1_200) throw new IllegalArgumentException(where + " frameTicks must be 0-1200");
		if (!Double.isFinite(min) || !Double.isFinite(max) || !Double.isFinite(step) || step < 0) {
			throw new IllegalArgumentException(where + " has an invalid range");
		}
		if ((kind == Kind.SLIDER || kind == Kind.PROGRESS) && !(max > min)) {
			throw new IllegalArgumentException(where + " needs max greater than min");
		}
		if (kind == Kind.TEXT_FIELD && (max < 1 || max > MAX_FIELD_LENGTH)) {
			throw new IllegalArgumentException(where + " maximum length must be 1-" + MAX_FIELD_LENGTH);
		}
		if (kind == Kind.SLOT && (slot < 0 || slot > 107)) throw new IllegalArgumentException(where + " slot index is invalid");
		if (scale < 1 || scale > 4) throw new IllegalArgumentException(where + " scale must be 1-4");
		align = align == null ? Align.LEFT : align;
		direction = direction == null ? Direction.LEFT_TO_RIGHT : direction;
		if (tab != null && !tab.matches(ID)) throw new IllegalArgumentException(where + " tab must be a tab id");
		options = options == null ? List.of() : List.copyOf(options);
		if (options.size() > MAX_OPTIONS) throw new IllegalArgumentException(where + " has more than 8 options");
		for (String option : options) {
			if (option == null || !option.matches(ID + ":.{1,32}")) {
				throw new IllegalArgumentException(where + " option '" + option + "' must look like id:Label");
			}
		}
		if (slice < 0 || slice > MAX_SLICE) throw new IllegalArgumentException(where + " nine-slice border must be 0-" + MAX_SLICE);
		gauge = gauge == null ? Gauge.BAR : gauge;
		if (gauge != Gauge.BAR && kind != Kind.PROGRESS) {
			throw new IllegalArgumentException(where + " gauge styles are for progress widgets");
		}
		if (segments < 0 || segments > MAX_SEGMENTS) throw new IllegalArgumentException(where + " segments must be 0-" + MAX_SEGMENTS);
		if (hold && kind != Kind.BUTTON) throw new IllegalArgumentException(where + " only buttons can be held");
		if (hold && binding != null && !ScreenBinding.parse(binding).writable()) {
			throw new IllegalArgumentException(where + " held button must bind a writable value (it writes 1 while held)");
		}
		animation = animation == null ? Animation.NONE : animation;
		if ((animation == Animation.SCROLL_X || animation == Animation.SCROLL_Y) && texture == null && frames.isEmpty()) {
			throw new IllegalArgumentException(where + " scroll animation needs a texture");
		}
		if (ellipsis && (kind != Kind.LABEL || width <= 0)) {
			throw new IllegalArgumentException(where + " ellipsis is for labels with a width (withWidth)");
		}
		sample = optionalText(sample, where + " sample", 256);
		if (sample != null && kind != Kind.LABEL) throw new IllegalArgumentException(where + " sample is for labels");
		if (kind == Kind.TABS && options.isEmpty()) throw new IllegalArgumentException(where + " needs tabs (id:Label)");
		if (kind == Kind.IMAGE && texture == null) throw new IllegalArgumentException(where + " needs a texture");
		if (kind == Kind.ITEM && text == null && binding == null) {
			throw new IllegalArgumentException(where + " needs an item id (text) or a binding naming one");
		}
		if ((kind == Kind.BUTTON || kind == Kind.LABEL) && text == null && texture == null) {
			throw new IllegalArgumentException(where + " needs text");
		}
	}

	private static String optionalText(String value, String description, int max) {
		if (value == null) return null;
		String normalized = value.replace("\r\n", "\n").replace('\r', '\n');
		if (normalized.length() > max) throw new IllegalArgumentException(description + " exceeds " + max + " characters");
		if (normalized.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n')) {
			throw new IllegalArgumentException(description + " contains control characters");
		}
		return normalized;
	}

	private static String checkBinding(String value, String description) {
		if (value == null) return null;
		try {
			ScreenBinding.parse(value);
		} catch (IllegalArgumentException error) {
			throw new IllegalArgumentException(description + ": " + error.getMessage());
		}
		return value;
	}

	/** The pixel box the widget occupies (sizes filled in from kind defaults). */
	public int effectiveWidth() {
		if (width > 0) return width;
		return switch (kind) {
			case SLOT -> 18;
			case ITEM -> 16 * scale;
			case TOGGLE -> 12;
			case BUTTON -> 60;
			case SLIDER, TEXT_FIELD -> 100;
			default -> 1;
		};
	}

	public int effectiveHeight() {
		if (height > 0) return height;
		return switch (kind) {
			case SLOT -> 18;
			case ITEM -> 16 * scale;
			case BUTTON, SLIDER -> 20;
			case TEXT_FIELD, TABS -> 16;
			case TOGGLE -> 12;
			case LABEL -> 9 * scale;
			default -> 1;
		};
	}

	// ---- factories ---------------------------------------------------------------------------------------------

	/** A filled rectangle (frames, insets, backgrounds); {@code withTexture} draws a picture over it. */
	public static DynamicWidget panel(int x, int y, int width, int height) {
		return base(Kind.PANEL, null, x, y, width, height).background(0xFF8B8B8B).build();
	}

	/** Text (a template with {binding} placeholders; \n breaks lines; {@code withWidth} wraps). */
	public static DynamicWidget label(int x, int y, String text) {
		return base(Kind.LABEL, null, x, y, 0, 0).text(text).color(0xFF404040).build();
	}

	/** A push button: clicking calls screenAction with action "click". */
	public static DynamicWidget button(String id, int x, int y, int width, int height, String label) {
		return base(Kind.BUTTON, id, x, y, width, height).text(label).color(0xFFFFFFFF).build();
	}

	/** A horizontal slider writing {@code binding} (min..max, snapped to step when step > 0). */
	public static DynamicWidget slider(String id, int x, int y, int width, String binding, double min, double max) {
		return base(Kind.SLIDER, id, x, y, width, 20).binding(binding).range(min, max).color(0xFFFFFFFF).build();
	}

	/** A check box writing 1/0 to {@code binding}, with a label to its right. */
	public static DynamicWidget toggle(String id, int x, int y, String binding, String label) {
		return base(Kind.TOGGLE, id, x, y, 0, 0).binding(binding).text(label).color(0xFF404040).build();
	}

	/** A one-line text box; Enter or leaving it writes the text to {@code binding} (max 32 characters by default). */
	public static DynamicWidget textField(String id, int x, int y, int width, String binding) {
		return base(Kind.TEXT_FIELD, id, x, y, width, 16).binding(binding).range(0, 32).color(0xFFFFFFFF).build();
	}

	/** A real item slot of the host's inventory (storage or workstation block), index {@code slot}. */
	public static DynamicWidget slot(int x, int y, int slot) {
		DynamicWidget.Builder builder = base(Kind.SLOT, null, x, y, 18, 18);
		builder.slot = slot;
		return builder.build();
	}

	/** A bar filled by {@code binding} between min and max (default 0..100). */
	public static DynamicWidget progress(int x, int y, int width, int height, String binding) {
		return base(Kind.PROGRESS, null, x, y, width, height).binding(binding).range(0, 100)
				.color(0xFF3AC23A).background(0xFF373737).build();
	}

	/** A picture from the screen spec's textures, stretched over the box. */
	public static DynamicWidget image(int x, int y, int width, int height, String texture) {
		Builder builder = base(Kind.IMAGE, null, x, y, width, height);
		builder.texture = texture;
		return builder.build();
	}

	/** Scrolling rows: one per line of the bound text. Clicking a row calls screenAction "select" (number = row). */
	public static DynamicWidget list(String id, int x, int y, int width, int height, String binding) {
		return base(Kind.LIST, id, x, y, width, height).binding(binding).color(0xFFE0E0E0).background(0xFF000000).build();
	}

	/** A tab bar; widgets with {@code withTab(id)} show only while their tab is selected. Options are "id:Label". */
	public static DynamicWidget tabs(String id, int x, int y, String... tabs) {
		Builder builder = base(Kind.TABS, id, x, y, 0, 16).color(0xFF404040);
		builder.options = List.of(tabs);
		return builder.build();
	}

	/** An item icon: {@code item} is an id like minecraft:diamond, or use {@code withBinding} to a value naming one. */
	public static DynamicWidget item(int x, int y, String item) {
		return base(Kind.ITEM, null, x, y, 0, 0).text(item).build();
	}

	// ---- refinements -------------------------------------------------------------------------------------------

	public DynamicWidget withId(String value) { Builder b = copy(); b.id = value; return b.build(); }
	public DynamicWidget withSize(int w, int h) { Builder b = copy(); b.width = w; b.height = h; return b.build(); }
	public DynamicWidget withWidth(int value) { Builder b = copy(); b.width = value; return b.build(); }
	public DynamicWidget withText(String value) { Builder b = copy(); b.text = value; return b.build(); }
	public DynamicWidget withBinding(String value) { Builder b = copy(); b.binding = value; return b.build(); }
	/** Shown only while this binding is non-zero / non-empty. */
	public DynamicWidget withWhen(String value) { Builder b = copy(); b.when = value; return b.build(); }
	/** Clickable only while this binding is non-zero / non-empty (greyed out otherwise). */
	public DynamicWidget withEnabledWhen(String value) { Builder b = copy(); b.enabledWhen = value; return b.build(); }
	/** Text or fill colour, ARGB (0xFFRRGGBB). */
	public DynamicWidget withColor(int argb) { Builder b = copy(); b.color = argb; return b.build(); }
	public DynamicWidget withBackground(int argb) { Builder b = copy(); b.background = argb; return b.build(); }
	/** A 1-pixel outline, ARGB (0 = none). */
	public DynamicWidget withBorder(int argb) { Builder b = copy(); b.border = argb; return b.build(); }
	/** Draws this texture id (declared on the spec) as the widget's face: panel/button/image picture, progress fill. */
	public DynamicWidget withTexture(String id) { Builder b = copy(); b.texture = id; return b.build(); }
	/** Animates an image (or panel/button face) through texture ids, {@code ticks} each. */
	public DynamicWidget withFrames(int ticks, String... ids) {
		Builder b = copy();
		b.frameTicks = ticks;
		b.frames = List.of(ids);
		return b.build();
	}
	public DynamicWidget withRange(double low, double high) { return copy().range(low, high).build(); }
	public DynamicWidget withStep(double value) { Builder b = copy(); b.step = value; return b.build(); }
	/** Text-field maximum length (1-256). */
	public DynamicWidget withMaxLength(int value) { Builder b = copy(); b.max = value; return b.build(); }
	public DynamicWidget withScale(int value) { Builder b = copy(); b.scale = value; return b.build(); }
	public DynamicWidget withAlign(Align value) { Builder b = copy(); b.align = value; return b.build(); }
	public DynamicWidget withDirection(Direction value) { Builder b = copy(); b.direction = value; return b.build(); }
	public DynamicWidget withShadow(boolean value) { Builder b = copy(); b.shadow = value; return b.build(); }
	/** Shown only while the tab bar has this tab selected. */
	public DynamicWidget withTab(String value) { Builder b = copy(); b.tab = value; return b.build(); }
	public DynamicWidget withTooltip(String value) { Builder b = copy(); b.tooltip = value; return b.build(); }

	/**
	 * Draws the texture nine-sliced: the outer {@code border} texture pixels of each edge keep their size and only the
	 * middle stretches, so one small frame texture fits any widget size (panels, buttons, progress fills, images).
	 */
	public DynamicWidget withNineSlice(int border) { Builder b = copy(); b.slice = border; return b.build(); }
	/** A progress widget's look: bar (default), ring, arc, dial, or segments. */
	public DynamicWidget withGauge(Gauge value) { Builder b = copy(); b.gauge = value; return b.build(); }
	/** Segment count for {@code Gauge.SEGMENTS} (2-32; default 10). */
	public DynamicWidget withSegments(int value) { Builder b = copy(); b.segments = value; return b.build(); }
	/**
	 * A button the player holds down (a crank, a bellows, a charge-up): screenAction gets "press" then "release",
	 * and a writable binding reads 1 while it is held and 0 otherwise. Releasing or closing the screen lets go.
	 */
	public DynamicWidget withHold() { Builder b = copy(); b.hold = true; return b.build(); }
	public DynamicWidget withAnimation(Animation value) { Builder b = copy(); b.animation = value; return b.build(); }
	/** A label with a width stays on one line and ends in "..." when its text is longer (instead of wrapping). */
	public DynamicWidget withEllipsis() { Builder b = copy(); b.ellipsis = true; return b.build(); }
	/**
	 * The longest text this label shows, as the player reads it (e.g. "Banked fire, 3 cells"): the preview draws it
	 * and verify checks it for overlap. Without one, values the preview cannot know draw as 16 characters.
	 */
	public DynamicWidget withSample(String value) { Builder b = copy(); b.sample = value; return b.build(); }

	/** Whether the text changes at runtime (has {binding} placeholders). */
	public boolean dynamicText() {
		return text != null && !ScreenBinding.placeholders(text).isEmpty();
	}

	/** Texture ids this widget draws. */
	public List<String> textureIds() {
		if (texture == null && frames.isEmpty()) return List.of();
		java.util.ArrayList<String> ids = new java.util.ArrayList<>();
		if (texture != null) ids.add(texture);
		ids.addAll(frames);
		return ids;
	}

	/** Every binding this widget reads, including template placeholders. */
	public List<String> bindings() {
		java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
		if (binding != null) found.add(binding);
		if (when != null) found.add(when);
		if (enabledWhen != null) found.add(enabledWhen);
		if (text != null) {
			for (ScreenBinding.Placeholder placeholder : ScreenBinding.placeholders(text)) found.add(placeholder.binding());
		}
		return List.copyOf(found);
	}

	private static Builder base(Kind kind, String id, int x, int y, int width, int height) {
		Builder builder = new Builder();
		builder.kind = kind;
		builder.id = id;
		builder.x = x;
		builder.y = y;
		builder.width = width;
		builder.height = height;
		return builder;
	}

	private Builder copy() {
		Builder b = new Builder();
		b.kind = kind; b.id = id; b.x = x; b.y = y; b.width = width; b.height = height; b.text = text;
		b.binding = binding; b.when = when; b.enabledWhen = enabledWhen; b.color = color; b.background = background;
		b.border = border; b.texture = texture; b.frames = frames; b.frameTicks = frameTicks; b.min = min; b.max = max;
		b.step = step; b.slot = slot; b.scale = scale; b.align = align; b.direction = direction; b.shadow = shadow;
		b.tab = tab; b.tooltip = tooltip; b.options = options; b.slice = slice; b.gauge = gauge; b.segments = segments;
		b.hold = hold; b.animation = animation; b.ellipsis = ellipsis; b.sample = sample;
		return b;
	}

	/** Mutable copy used by factories, withers, and JSON decoding. */
	static final class Builder {
		Kind kind;
		String id;
		int x;
		int y;
		int width;
		int height;
		String text;
		String binding;
		String when;
		String enabledWhen;
		int color = 0xFFFFFFFF;
		int background;
		int border;
		String texture;
		List<String> frames = List.of();
		int frameTicks = 10;
		double min;
		double max = 1;
		double step;
		int slot;
		int scale = 1;
		Align align = Align.LEFT;
		Direction direction = Direction.LEFT_TO_RIGHT;
		boolean shadow;
		String tab;
		String tooltip;
		List<String> options = List.of();
		int slice;
		Gauge gauge = Gauge.BAR;
		int segments;
		boolean hold;
		Animation animation = Animation.NONE;
		boolean ellipsis;
		String sample;

		Builder text(String value) { text = value; return this; }
		Builder binding(String value) { binding = value; return this; }
		Builder color(int value) { color = value; return this; }
		Builder background(int value) { background = value; return this; }
		Builder range(double low, double high) { min = low; max = high; return this; }

		DynamicWidget build() {
			return new DynamicWidget(kind, id, x, y, width, height, text, binding, when, enabledWhen, color, background,
					border, texture, frames, frameTicks, min, max, step, slot, scale, align, direction, shadow, tab,
					tooltip, options, slice, gauge, segments, hold, animation, ellipsis, sample);
		}
	}
}
