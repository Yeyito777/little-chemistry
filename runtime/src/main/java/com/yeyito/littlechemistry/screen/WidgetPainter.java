package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lays out and draws generated widgets onto any {@link Canvas}: the game's GUI on clients and a pixel canvas in
 * {@code preview}, so the model sees the layout players get. Coordinates passed to the canvas are relative to the
 * screen's top-left corner.
 */
public final class WidgetPainter {
	public static final int LINE = 10;
	public static final int ROW = 11;
	public static final int DISABLED_TEXT = 0xFFA0A0A0;
	/** Vanilla's container background; also the default backdrop. */
	public static final int LIGHT_BACKDROP = 0xFFC6C6C6;
	/** The default label/toggle text colour (vanilla container labels), lightened on dark backdrops. */
	public static final int DEFAULT_TEXT = 0xFF404040;
	private static final int LIGHT_TEXT = 0xFFE0E0E0;

	private WidgetPainter() {
	}

	/** Drawing primitives in GUI pixels. Colours are ARGB. */
	public interface Canvas {
		void fill(int x0, int y0, int x1, int y1, int argb);

		/** Text 9 pixels tall at scale 1, top-left at (x, y). */
		void text(String text, int x, int y, int argb, boolean shadow, int scale);

		int textWidth(String text);

		void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1, float v1);

		/** The 16x16 item icon for an item id, drawn at {@code scale}. */
		void item(String itemId, int x, int y, int scale);

		/** A vanilla 18x18 slot frame with its top-left at (x, y). */
		void slot(int x, int y);

		/** A vanilla button face. */
		void button(int x, int y, int width, int height, boolean hovered, boolean active);

		/** Lines of {@code text} wrapped to {@code width} pixels. */
		List<String> wrap(String text, int width);
	}

	/** What the screen knows about each widget right now. */
	public interface State {
		String value(String binding);

		default String expand(String template) {
			return ScreenBinding.expand(template, this::value);
		}

		/** A label's text as drawn now (a preview may draw its longest sample instead). */
		default String labelText(DynamicWidget label) {
			return expand(label.text() == null ? "" : label.text());
		}

		boolean tabActive(String tab);

		/** Index of the widget under the mouse, or -1. */
		int hovered();

		/** Index of the focused text field, or -1. */
		int focused();

		/** Text being edited in field {@code index}, or null to show its bound value. */
		String editing(int index);

		int scroll(int index);

		int selected(int index);

		/** A slider position the player is dragging, or NaN. */
		double dragging(int index);

		long ticks();

		/** The screen's background colour under the widgets (ARGB). */
		default int backdrop() {
			return LIGHT_BACKDROP;
		}

		/** The look default colours come from ({@link ScreenTheme#VANILLA} unless the spec chose one). */
		default ScreenTheme theme() {
			return ScreenTheme.VANILLA;
		}

		/** Whether held button {@code index} is down right now. */
		default boolean pressed(int index) {
			return false;
		}

		/** The fraction a gauge shows: clients ease toward {@code target} so synced jumps glide. */
		default double shown(int index, double target) {
			return target;
		}

		/** Partial tick for smooth animation (0..1). */
		default float partialTick() {
			return 0;
		}
	}

	public static void paint(Canvas canvas, List<DynamicWidget> widgets, Map<String, DynamicTextureSpec> textures,
			State state) {
		ScreenTheme theme = state.theme();
		for (int index = 0; index < widgets.size(); index++) {
			DynamicWidget widget = widgets.get(index);
			if (!visible(widget, state)) continue;
			boolean enabled = widget.enabledWhen() == null || ScreenBinding.truthy(state.value(widget.enabledWhen()));
			if (theme != ScreenTheme.VANILLA) {
				widget = themed(widget, theme);
			} else if (widget.color() == DEFAULT_TEXT && (widget.kind() == DynamicWidget.Kind.LABEL
					|| widget.kind() == DynamicWidget.Kind.TOGGLE) && dark(backdropAt(widgets, index, state))) {
				widget = widget.withColor(LIGHT_TEXT);
			}
			draw(canvas, widget, index, textures, state, enabled);
			if (widget.animation() == DynamicWidget.Animation.PULSE) pulse(canvas, widget, widgets, index, state);
		}
	}

	/** The widget with its factory-default colours replaced by the theme's (colours it chose itself stay). */
	static DynamicWidget themed(DynamicWidget w, ScreenTheme t) {
		return switch (w.kind()) {
			case PANEL -> w.background() == 0xFF8B8B8B ? w.withBackground(t.inset()) : w;
			case LABEL, TOGGLE, TABS -> w.color() == DEFAULT_TEXT ? w.withColor(t.text()) : w;
			case BUTTON -> w.color() == 0xFFFFFFFF ? w.withColor(t.buttonText()) : w;
			case PROGRESS -> {
				DynamicWidget out = w.color() == 0xFF3AC23A ? w.withColor(t.accent()) : w;
				yield out.background() == 0xFF373737 ? out.withBackground(t.track()) : out;
			}
			case LIST -> {
				DynamicWidget out = w.color() == 0xFFE0E0E0 ? w.withColor(t.text()) : w;
				yield out.background() == 0xFF000000 ? out.withBackground(t.field()) : out;
			}
			default -> w;
		};
	}

	/** Breathing: the widget fades toward what is under it and back, about once a second (frameTicks sets the pace). */
	private static void pulse(Canvas c, DynamicWidget w, List<DynamicWidget> widgets, int index, State state) {
		double period = Math.max(4, w.frameTicks() * 2);
		double phase = (state.ticks() + state.partialTick()) / period * Math.PI * 2;
		int alpha = (int) Math.round((0.5 - 0.5 * Math.cos(phase)) * 0.65 * 255);
		if (alpha <= 0) return;
		int under = backdropAt(widgets, index, state);
		c.fill(w.x(), w.y(), w.x() + w.effectiveWidth(), w.y() + w.effectiveHeight(), alpha << 24 | (under & 0xFFFFFF));
	}

	/** The colour under a widget's top-left: the last opaque panel drawn before it that contains it, else the screen. */
	static int backdropAt(List<DynamicWidget> widgets, int index, State state) {
		DynamicWidget widget = widgets.get(index);
		for (int i = index - 1; i >= 0; i--) {
			DynamicWidget panel = widgets.get(i);
			if (panel.kind() != DynamicWidget.Kind.PANEL || (panel.background() >>> 24) < 128) continue;
			if (widget.x() >= panel.x() && widget.y() >= panel.y() && widget.x() < panel.x() + panel.effectiveWidth()
					&& widget.y() < panel.y() + panel.effectiveHeight() && visible(panel, state)) {
				return panel.background();
			}
		}
		return ScreenTheme.pick(state.backdrop(), LIGHT_BACKDROP, state.theme().panel());
	}

	static boolean dark(int argb) {
		if ((argb >>> 24) < 128) return false;
		double luminance = 0.2126 * (argb >> 16 & 255) + 0.7152 * (argb >> 8 & 255) + 0.0722 * (argb & 255);
		return luminance < 100;
	}

	public static boolean visible(DynamicWidget widget, State state) {
		if (widget.tab() != null && !state.tabActive(widget.tab())) return false;
		return widget.when() == null || ScreenBinding.truthy(state.value(widget.when()));
	}

	public static boolean enabled(DynamicWidget widget, State state) {
		return widget.enabledWhen() == null || ScreenBinding.truthy(state.value(widget.enabledWhen()));
	}

	private static void draw(Canvas c, DynamicWidget w, int index, Map<String, DynamicTextureSpec> textures, State state,
			boolean enabled) {
		int x = w.x();
		int y = w.y();
		int width = w.effectiveWidth();
		int height = w.effectiveHeight();
		boolean hovered = state.hovered() == index && enabled;
		switch (w.kind()) {
			case PANEL -> {
				if ((w.background() >>> 24) != 0) c.fill(x, y, x + width, y + height, w.background());
				DynamicTextureSpec texture = frame(w, textures, state.ticks());
				if (texture != null) face(c, w, texture, x, y, width, height, state);
				outline(c, x, y, width, height, w.border());
			}
			case LABEL -> label(c, w, state);
			case BUTTON -> {
				DynamicTextureSpec texture = frame(w, textures, state.ticks());
				boolean pressed = state.pressed(index);
				ScreenTheme theme = state.theme();
				if (texture != null) {
					face(c, w, texture, x, y, width, height, state);
					if (hovered) c.fill(x, y, x + width, y + height, 0x30FFFFFF);
					if (!enabled) c.fill(x, y, x + width, y + height, 0x80000000);
				} else if ((w.background() >>> 24) != 0) {
					c.fill(x, y, x + width, y + height, w.background());
					if (hovered) c.fill(x, y, x + width, y + height, 0x30FFFFFF);
					if (!enabled) c.fill(x, y, x + width, y + height, 0x60000000);
				} else if (theme.flat()) {
					c.fill(x, y, x + width, y + height, !enabled ? theme.track() : hovered ? theme.buttonHover() : theme.button());
					outline(c, x, y, width, height, theme.edge());
				} else {
					c.button(x, y, width, height, hovered, enabled);
				}
				if (pressed) c.fill(x, y, x + width, y + height, 0x50000000);
				outline(c, x, y, width, height, w.border());
				if (w.text() != null) {
					String text = fit(c, state.expand(w.text()), width - 4);
					c.text(text, x + (width - c.textWidth(text)) / 2, y + (height - 8) / 2,
							enabled ? w.color() : DISABLED_TEXT, true, 1);
				}
			}
			case SLIDER -> {
				double fraction = sliderFraction(w, state, index);
				ScreenTheme theme = state.theme();
				c.fill(x, y, x + width, y + height, (w.background() >>> 24) != 0 ? w.background() : theme.field());
				outline(c, x, y, width, height, w.border() != 0 ? w.border() : theme.fieldEdge());
				int handle = x + (int) Math.round(fraction * (width - 8));
				c.fill(handle, y, handle + 8, y + height, !enabled ? 0xFF6F6F6F : theme.flat()
						? (hovered ? theme.buttonHover() : theme.button()) : (hovered ? 0xFFFFFFFF : 0xFFC6C6C6));
				outline(c, handle, y, 8, height, theme.flat() ? theme.edge() : 0xFF373737);
				double value = w.min() + fraction * (w.max() - w.min());
				String label = w.text() == null ? ScreenBinding.format(value, w.step() > 0 && w.step() < 1 ? 1 : -1)
						: state.expand(w.text());
				label = fit(c, label, width - 4);
				c.text(label, x + (width - c.textWidth(label)) / 2, y + (height - 8) / 2,
						enabled ? w.color() : DISABLED_TEXT, true, 1);
			}
			case TOGGLE -> {
				boolean on = ScreenBinding.truthy(state.value(w.binding()));
				int box = Math.min(width, height);
				ScreenTheme theme = state.theme();
				boolean flat = theme.flat();
				c.fill(x, y, x + box, y + box, flat ? theme.fieldEdge() : 0xFF373737);
				c.fill(x + 1, y + 1, x + box - 1, y + box - 1, (w.background() >>> 24) != 0 ? w.background()
						: flat ? (hovered ? theme.buttonHover() : theme.field()) : hovered ? 0xFFA8A8A8 : 0xFF8B8B8B);
				if (on) c.fill(x + 3, y + 3, x + box - 3, y + box - 3, (w.border() >>> 24) != 0 ? w.border() : theme.accent());
				if (w.text() != null) {
					c.text(state.expand(w.text()), x + box + 4, y + (box - 8) / 2, enabled ? w.color() : DISABLED_TEXT,
							w.shadow(), 1);
				}
			}
			case TEXT_FIELD -> {
				boolean focused = state.focused() == index;
				ScreenTheme theme = state.theme();
				c.fill(x, y, x + width, y + height, focused || hovered
						? (theme.flat() ? theme.accent() : 0xFFFFFFFF) : theme.fieldEdge());
				c.fill(x + 1, y + 1, x + width - 1, y + height - 1, (w.background() >>> 24) != 0 ? w.background() : theme.field());
				String editing = state.editing(index);
				String text = editing != null ? editing : state.value(w.binding());
				int textY = y + (height - 8) / 2;
				if ((text == null || text.isEmpty()) && !focused && w.text() != null) {
					c.text(fit(c, w.text(), width - 8), x + 4, textY, 0xFF707070, false, 1);
				} else {
					String shown = text == null ? "" : text;
					while (c.textWidth(shown + "_") > width - 8 && !shown.isEmpty()) shown = shown.substring(1);
					if (focused && (state.ticks() / 6) % 2 == 0) shown = shown + "_";
					c.text(shown, x + 4, textY, enabled ? w.color() : DISABLED_TEXT, true, 1);
				}
			}
			case SLOT -> slot(c, x, y, state.theme());
			case PROGRESS -> {
				double raw = ScreenBinding.number(state.value(w.binding()));
				double fraction = state.shown(index, Double.isNaN(raw) ? 0 : clamp01((raw - w.min()) / (w.max() - w.min())));
				if (w.gauge() != DynamicWidget.Gauge.BAR) {
					gauge(c, w, fraction, state);
					break;
				}
				if ((w.background() >>> 24) != 0) c.fill(x, y, x + width, y + height, w.background());
				int fw = (int) Math.round(width * fraction);
				int fh = (int) Math.round(height * fraction);
				int[] r = switch (w.direction()) {
					case LEFT_TO_RIGHT -> new int[] {x, y, x + fw, y + height};
					case RIGHT_TO_LEFT -> new int[] {x + width - fw, y, x + width, y + height};
					case TOP_TO_BOTTOM -> new int[] {x, y, x + width, y + fh};
					case BOTTOM_TO_TOP -> new int[] {x, y + height - fh, x + width, y + height};
				};
				DynamicTextureSpec texture = frame(w, textures, state.ticks());
				if (r[2] > r[0] && r[3] > r[1]) {
					if (texture != null && (w.slice() > 0 || w.animation() != DynamicWidget.Animation.NONE)) {
						face(c, w, texture, r[0], r[1], r[2] - r[0], r[3] - r[1], state);
					} else if (texture != null) {
						c.texture(texture, r[0], r[1], r[2] - r[0], r[3] - r[1], (float) (r[0] - x) / width,
								(float) (r[1] - y) / height, (float) (r[2] - x) / width, (float) (r[3] - y) / height);
					} else {
						c.fill(r[0], r[1], r[2], r[3], w.color());
					}
				}
				outline(c, x, y, width, height, w.border());
				if (w.text() != null) {
					String text = state.expand(w.text());
					c.text(text, x + (width - c.textWidth(text)) / 2, y + (height - 8) / 2, 0xFFFFFFFF, true, 1);
				}
			}
			case IMAGE -> {
				DynamicTextureSpec texture = frame(w, textures, state.ticks());
				if (texture != null) face(c, w, texture, x, y, width, height, state);
				outline(c, x, y, width, height, w.border());
			}
			case LIST -> {
				if ((w.background() >>> 24) != 0) c.fill(x, y, x + width, y + height, w.background());
				outline(c, x, y, width, height, w.border() != 0 ? w.border()
						: state.theme().flat() ? state.theme().fieldEdge() : 0xFF555555);
				List<String> rows = rows(state.value(w.binding()));
				int visible = Math.max(1, (height - 2) / ROW);
				int scroll = Math.max(0, Math.min(state.scroll(index), Math.max(0, rows.size() - visible)));
				boolean bar = rows.size() > visible;
				int textWidth = width - 6 - (bar ? 4 : 0);
				for (int row = 0; row < visible && scroll + row < rows.size(); row++) {
					int ry = y + 1 + row * ROW;
					int rowIndex = scroll + row;
					if (state.selected(index) == rowIndex) c.fill(x + 1, ry, x + width - 1 - (bar ? 4 : 0), ry + ROW, 0x60FFFFFF);
					c.text(fit(c, rows.get(rowIndex), textWidth), x + 3, ry + 2, w.color(), false, 1);
				}
				if (bar) {
					int track = height - 2;
					int thumb = Math.max(6, track * visible / rows.size());
					int top = y + 1 + (track - thumb) * scroll / Math.max(1, rows.size() - visible);
					c.fill(x + width - 5, y + 1, x + width - 1, y + height - 1, 0xFF202020);
					c.fill(x + width - 5, top, x + width - 1, top + thumb, 0xFF9A9A9A);
				}
			}
			case TABS -> {
				int[][] rects = tabRects(c, w);
				for (int tab = 0; tab < rects.length; tab++) {
					String option = w.options().get(tab);
					String id = option.substring(0, option.indexOf(':'));
					String label = option.substring(option.indexOf(':') + 1);
					boolean active = state.tabActive(id);
					int[] r = rects[tab];
					ScreenTheme theme = state.theme();
					boolean flat = theme.flat();
					c.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], flat ? theme.edge() : 0xFF373737);
					c.fill(r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + r[3] - (active ? 0 : 1),
							active ? ((w.background() >>> 24) != 0 ? w.background() : theme.panel())
									: flat ? theme.inset() : 0xFF8B8B8B);
					if (flat && active) c.fill(r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + 2, theme.accent());
					c.text(label, r[0] + 5, r[1] + (r[3] - 8) / 2, active ? w.color() : flat ? theme.dimText() : 0xFF505050,
							false, 1);
				}
			}
			case ITEM -> {
				String item = w.binding() != null ? state.value(w.binding()) : w.text();
				if (item != null && !item.isEmpty()) c.item(item, x, y, w.scale());
			}
		}
	}

	/**
	 * The lines a label shows: split at line breaks, wrapped at its width, or (with ellipsis) one line cut to the
	 * width ending in "...".
	 */
	public static List<String> labelLines(DynamicWidget w, String text, java.util.function.ToIntFunction<String> width,
			java.util.function.BiFunction<String, Integer, List<String>> wrap) {
		int scale = w.scale();
		List<String> lines = new ArrayList<>();
		if (w.ellipsis()) {
			lines.add(ellipsize(text.replace('\n', ' '), Math.max(1, w.width() / scale), width));
			return lines;
		}
		for (String line : text.split("\n", -1)) {
			if (w.width() > 0) lines.addAll(wrap.apply(line, Math.max(1, w.width() / scale)));
			else lines.add(line);
		}
		return lines;
	}

	/** {@code text} cut to {@code max} text pixels, ending in "..." when it had to be cut. */
	public static String ellipsize(String text, int max, java.util.function.ToIntFunction<String> width) {
		if (width.applyAsInt(text) <= max) return text;
		int end = text.length();
		while (end > 0 && width.applyAsInt(text.substring(0, end).stripTrailing() + "...") > max) end--;
		return text.substring(0, end).stripTrailing() + "...";
	}

	private static void label(Canvas c, DynamicWidget w, State state) {
		String text = state.labelText(w);
		int scale = w.scale();
		List<String> lines = labelLines(w, text, c::textWidth, c::wrap);
		int lineY = w.y();
		for (String line : lines) {
			int lineWidth = c.textWidth(line) * scale;
			int lineX = switch (w.align()) {
				case LEFT -> w.x();
				case CENTER -> w.width() > 0 ? w.x() + (w.width() - lineWidth) / 2 : w.x() - lineWidth / 2;
				case RIGHT -> w.width() > 0 ? w.x() + w.width() - lineWidth : w.x() - lineWidth;
			};
			c.text(line, lineX, lineY, w.color(), w.shadow(), scale);
			lineY += LINE * scale;
		}
	}

	/** Slider fraction from the drag in progress or the bound value. */
	public static double sliderFraction(DynamicWidget w, State state, int index) {
		double dragging = state.dragging(index);
		if (!Double.isNaN(dragging)) return clamp01(dragging);
		double value = ScreenBinding.number(state.value(w.binding()));
		return Double.isNaN(value) ? 0 : clamp01((value - w.min()) / (w.max() - w.min()));
	}

	/** Tab rectangles {x, y, w, h} of a tabs widget. */
	public static int[][] tabRects(Canvas c, DynamicWidget w) {
		int[][] rects = new int[w.options().size()][];
		int x = w.x();
		for (int tab = 0; tab < rects.length; tab++) {
			String option = w.options().get(tab);
			int width = c.textWidth(option.substring(option.indexOf(':') + 1)) + 10;
			rects[tab] = new int[] {x, w.y(), width, w.effectiveHeight()};
			x += width + 1;
		}
		return rects;
	}

	/** The clickable box of a widget {x, y, w, h} (toggles include their label). */
	public static int[] bounds(Canvas c, DynamicWidget w, State state) {
		int width = w.effectiveWidth();
		int height = w.effectiveHeight();
		if (w.kind() == DynamicWidget.Kind.TOGGLE && w.text() != null) {
			width = Math.min(width, height) + 4 + c.textWidth(state.expand(w.text()));
		}
		if (w.kind() == DynamicWidget.Kind.TABS) {
			int[][] rects = tabRects(c, w);
			int[] last = rects[rects.length - 1];
			width = last[0] + last[2] - w.x();
		}
		return new int[] {w.x(), w.y(), width, height};
	}

	public static List<String> rows(String value) {
		if (value == null || value.isEmpty()) return List.of();
		return List.of(value.split("\n", -1));
	}

	static DynamicTextureSpec frame(DynamicWidget w, Map<String, DynamicTextureSpec> textures, long ticks) {
		if (!w.frames().isEmpty()) {
			List<String> all = w.textureIds();
			int frame = (int) ((ticks / Math.max(1, w.frameTicks())) % all.size());
			return textures.get(all.get(frame));
		}
		return w.texture() == null ? null : textures.get(w.texture());
	}

	private static String fit(Canvas c, String text, int width) {
		if (text == null) return "";
		if (c.textWidth(text) <= width) return text;
		String cut = text;
		while (!cut.isEmpty() && c.textWidth(cut + "..") > width) cut = cut.substring(0, cut.length() - 1);
		return cut + "..";
	}

	public static void outline(Canvas c, int x, int y, int width, int height, int argb) {
		if ((argb >>> 24) == 0) return;
		c.fill(x, y, x + width, y + 1, argb);
		c.fill(x, y + height - 1, x + width, y + height, argb);
		c.fill(x, y + 1, x + 1, y + height - 1, argb);
		c.fill(x + width - 1, y + 1, x + width, y + height - 1, argb);
	}

	private static double clamp01(double value) {
		return Double.isNaN(value) ? 0 : Math.max(0, Math.min(1, value));
	}

	/** Draws a screen's frame: background colour or texture, outline, and title. */
	public static void frame(Canvas c, DynamicScreen screen, Map<String, DynamicTextureSpec> textures) {
		frame(c, screen, textures, ScreenTheme.VANILLA);
	}

	public static void frame(Canvas c, DynamicScreen screen, Map<String, DynamicTextureSpec> textures, ScreenTheme theme) {
		c.fill(0, 0, screen.width(), screen.height(), ScreenTheme.pick(screen.background(), LIGHT_BACKDROP, theme.panel()));
		DynamicTextureSpec background = screen.backgroundTexture() == null ? null : textures.get(screen.backgroundTexture());
		if (background != null) c.texture(background, 0, 0, screen.width(), screen.height(), 0, 0, 1, 1);
		outline(c, 0, 0, screen.width(), screen.height(), theme.edge());
		if (!screen.title().isEmpty()) {
			c.text(screen.title(), 8, 6, ScreenTheme.pick(screen.titleColor(), DEFAULT_TEXT, theme.title()), theme.flat(), 1);
		}
		if (screen.showsPlayerInventory()) {
			int px = screen.playerInventoryX();
			int py = screen.playerInventoryY();
			for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) slot(c, px + column * 18, py + row * 18, theme);
			for (int column = 0; column < 9; column++) slot(c, px + column * 18, py + 58, theme);
		}
	}

	/** An 18x18 slot frame: the vanilla sprite, or flat in the theme's colours. */
	public static void slot(Canvas c, int x, int y, ScreenTheme theme) {
		if (!theme.flat()) {
			c.slot(x, y);
			return;
		}
		c.fill(x, y, x + 18, y + 18, theme.slotEdge());
		c.fill(x + 1, y + 1, x + 17, y + 17, theme.slot());
	}

	// ---- textures: nine-slice and scrolling ---------------------------------------------------------------------

	/** Draws a widget's texture over a box: nine-sliced when it has a slice border, scrolling when animated. */
	static void face(Canvas c, DynamicWidget w, DynamicTextureSpec texture, int x, int y, int width, int height,
			State state) {
		if (width <= 0 || height <= 0) return;
		DynamicWidget.Animation animation = w.animation();
		if (animation == DynamicWidget.Animation.SCROLL_X || animation == DynamicWidget.Animation.SCROLL_Y) {
			int size = animation == DynamicWidget.Animation.SCROLL_X ? width : height;
			double speed = 20.0 / Math.max(1, w.frameTicks());
			double offset = ((state.ticks() + state.partialTick()) * speed) % size / size;
			float o = (float) offset;
			if (animation == DynamicWidget.Animation.SCROLL_X) {
				int split = (int) Math.round(width * (1 - o));
				if (split > 0) c.texture(texture, x, y, split, height, o, 0, 1, 1);
				if (width - split > 0) c.texture(texture, x + split, y, width - split, height, 0, 0, o, 1);
			} else {
				int split = (int) Math.round(height * (1 - o));
				if (split > 0) c.texture(texture, x, y, width, split, 0, o, 1, 1);
				if (height - split > 0) c.texture(texture, x, y + split, width, height - split, 0, 0, 1, o);
			}
			return;
		}
		if (w.slice() <= 0) {
			c.texture(texture, x, y, width, height, 0, 0, 1, 1);
			return;
		}
		nineSlice(c, texture, x, y, width, height, w.slice());
	}

	/** The texture's {@code border}-pixel edges at their own size, the middle stretched to fill the box. */
	public static void nineSlice(Canvas c, DynamicTextureSpec texture, int x, int y, int width, int height, int border) {
		int tw = Math.max(1, texture.width());
		int th = Math.max(1, texture.height());
		int bx = Math.min(border, Math.min((tw - 1) / 2, width / 2));
		int by = Math.min(border, Math.min((th - 1) / 2, height / 2));
		int[] xs = {x, x + bx, x + width - bx, x + width};
		int[] ys = {y, y + by, y + height - by, y + height};
		float[] us = {0, bx / (float) tw, 1 - bx / (float) tw, 1};
		float[] vs = {0, by / (float) th, 1 - by / (float) th, 1};
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 3; column++) {
				int w = xs[column + 1] - xs[column];
				int h = ys[row + 1] - ys[row];
				if (w > 0 && h > 0) c.texture(texture, xs[column], ys[row], w, h, us[column], vs[row], us[column + 1], vs[row + 1]);
			}
		}
	}

	// ---- gauges -----------------------------------------------------------------------------------------------

	/** Ring, arc, dial, and segment gauges for a progress widget showing {@code fraction}. */
	static void gauge(Canvas c, DynamicWidget w, double fraction, State state) {
		int x = w.x();
		int y = w.y();
		int width = w.effectiveWidth();
		int height = w.effectiveHeight();
		int track = (w.background() >>> 24) != 0 ? w.background() : state.theme().track();
		switch (w.gauge()) {
			case SEGMENTS -> {
				int count = w.segments() >= 2 ? w.segments() : 10;
				boolean across = w.direction() == DynamicWidget.Direction.LEFT_TO_RIGHT
						|| w.direction() == DynamicWidget.Direction.RIGHT_TO_LEFT;
				int length = across ? width : height;
				int lit = (int) Math.round(fraction * count);
				for (int i = 0; i < count; i++) {
					int a = i * (length + 1) / count;
					int b = (i + 1) * (length + 1) / count - 1;
					boolean on = i < lit;
					int color = on ? w.color() : track;
					switch (w.direction()) {
						case LEFT_TO_RIGHT -> c.fill(x + a, y, x + b, y + height, color);
						case RIGHT_TO_LEFT -> c.fill(x + width - b, y, x + width - a, y + height, color);
						case TOP_TO_BOTTOM -> c.fill(x, y + a, x + width, y + b, color);
						case BOTTOM_TO_TOP -> c.fill(x, y + height - b, x + width, y + height - a, color);
					}
				}
			}
			case RING, ARC, DIAL -> {
				int size = Math.min(width, height);
				double cx = x + width / 2.0;
				double cy = y + height / 2.0;
				double outer = size / 2.0;
				boolean dial = w.gauge() == DynamicWidget.Gauge.DIAL;
				double thickness = dial ? Math.max(1.5, outer * 0.14) : Math.max(2, outer * 0.3);
				double start = w.gauge() == DynamicWidget.Gauge.RING ? 0 : 225;
				double sweep = w.gauge() == DynamicWidget.Gauge.RING ? 360 : 270;
				arc(c, cx, cy, outer, outer - thickness, start, sweep, track);
				if (!dial) {
					if (fraction > 0) arc(c, cx, cy, outer, outer - thickness, start, sweep * fraction, w.color());
				} else {
					double angle = Math.toRadians(start + sweep * fraction);
					double length = outer - 1;
					int steps = (int) Math.ceil(length);
					for (int i = 0; i <= steps; i++) {
						double t = i / (double) steps * length;
						int px = (int) Math.floor(cx + Math.sin(angle) * t);
						int py = (int) Math.floor(cy - Math.cos(angle) * t);
						c.fill(px, py, px + 1, py + 1, w.color());
					}
					int hub = Math.max(1, (int) Math.round(outer * 0.12));
					c.fill((int) Math.floor(cx) - hub, (int) Math.floor(cy) - hub, (int) Math.floor(cx) + hub + 1,
							(int) Math.floor(cy) + hub + 1, w.color());
				}
			}
			case BAR -> {
			}
		}
		outline(c, x, y, width, height, w.border());
		if (w.text() != null) {
			String text = state.expand(w.text());
			int color = state.theme().flat() && w.gauge() != DynamicWidget.Gauge.SEGMENTS ? state.theme().text() : 0xFFFFFFFF;
			int ty = w.gauge() == DynamicWidget.Gauge.SEGMENTS || w.gauge() == DynamicWidget.Gauge.RING
					? y + (height - 8) / 2 : y + height - 9;
			c.text(text, x + (width - c.textWidth(text)) / 2, ty, color, true, 1);
		}
	}

	/**
	 * Fills the part of the ring between radii {@code inner} and {@code outer} from {@code start} degrees (clockwise
	 * from 12 o'clock) through {@code sweep} degrees, as horizontal runs (one fill per run).
	 */
	public static void arc(Canvas c, double cx, double cy, double outer, double inner, double start, double sweep,
			int argb) {
		if (sweep <= 0 || (argb >>> 24) == 0) return;
		double o2 = outer * outer;
		double i2 = Math.max(0, inner) * Math.max(0, inner);
		int y0 = (int) Math.floor(cy - outer);
		int y1 = (int) Math.ceil(cy + outer);
		int x0 = (int) Math.floor(cx - outer);
		int x1 = (int) Math.ceil(cx + outer);
		for (int py = y0; py < y1; py++) {
			double dy = py + 0.5 - cy;
			int run = Integer.MIN_VALUE;
			for (int px = x0; px <= x1; px++) {
				boolean inside = false;
				if (px < x1) {
					double dx = px + 0.5 - cx;
					double d2 = dx * dx + dy * dy;
					if (d2 <= o2 && d2 >= i2) {
						double angle = Math.toDegrees(Math.atan2(dx, -dy));
						if (angle < 0) angle += 360;
						double relative = (angle - start) % 360;
						if (relative < 0) relative += 360;
						inside = sweep >= 360 || relative <= sweep;
					}
				}
				if (inside && run == Integer.MIN_VALUE) run = px;
				if (!inside && run != Integer.MIN_VALUE) {
					c.fill(run, py, px, py + 1, argb);
					run = Integer.MIN_VALUE;
				}
			}
		}
	}
}
