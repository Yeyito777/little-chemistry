package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.ability.layout.HudRect;
import com.yeyito.littlechemistry.ability.layout.HudSnap;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lays out and draws declared HUD pieces and the ability bar onto any {@link Canvas}: the game's GUI on clients and
 * a pixel canvas in {@code preview}, so the model sees exactly the layout players get. Pieces sharing an anchor stack
 * with a 2-pixel gap. Round shapes are drawn as cached row spans (a few dozen fills per dial), so a frame costs little.
 */
public final class HudPainter {
	public static final int GAP = 2;
	public static final int SLOT = 18;
	private static final int LINE = 10;
	private static final int MARGIN = 4;
	private static final Map<Long, short[]> SPANS = new LinkedHashMap<>(64, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, short[]> eldest) {
			return size() > 512;
		}
	};

	private HudPainter() {
	}

	/** Drawing primitives in GUI pixels. Colours are ARGB and blend by alpha. */
	public interface Canvas {
		void fill(int x0, int y0, int x1, int y1, int argb);

		/** Text with a drop shadow, top-left at (x, y), 9 pixels tall. */
		void text(String text, int x, int y, int argb);

		int textWidth(String text);

		/** Draws the (u0,v0)-(u1,v1) part of a texture (0..1 coordinates) stretched over the rectangle. */
		void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1, float v1);

		/** The 16x16 inventory icon of generated content {@code owner}. */
		void contentIcon(String owner, int x, int y);

		/** Draws what follows moved to (x, y) and scaled, until {@link #popTransform}. Only used with an {@link Arranger}. */
		default void pushTransform(int x, int y, float scale) {
			throw new UnsupportedOperationException("This canvas cannot move HUD pieces");
		}

		default void popTransform() {
		}
	}

	/**
	 * The player's own arrangement (the client's HUD layout editor): moves, scales and hides pieces and the ability
	 * bar. {@code piece} is null for the ability bar. Pieces the player placed leave their anchor's stack; the others
	 * stack as usual but step past placed boxes.
	 */
	public interface Arranger {
		/** The box for a piece of natural size {@code w x h} (scaled), or null to stack it at its anchor. */
		HudRect placed(Piece piece, int w, int h, int width, int height);

		boolean hidden(Piece piece);

		/** Whether hidden and resting pieces are drawn too (while editing). */
		default boolean editing() {
			return false;
		}

		/** Where a piece was drawn this frame (only called while editing). */
		default void drawn(Piece piece, HudRect box, int naturalWidth, int naturalHeight, boolean hidden) {
		}
	}

	/** Live values for bindings. Unknown values are NaN. */
	public interface Source {
		/** The number a readout shows (seconds for cooldowns and timers). */
		double number(HudBinding binding, String owner);

		/** 0..1 for bars and dials (cooldowns and timers: the part left). */
		double fraction(HudBinding binding, String owner, DynamicHudElement element);

		boolean atRest(HudBinding binding, String owner);

		String text(String key);

		/** Absolute bearing of a compass target in degrees clockwise from north, or NaN. */
		double bearing(String target, String owner, double range);

		/** The player's facing, degrees clockwise from north. */
		double heading();

		/** Entities for a radar: {dx, dz, argb} world offsets from the player. */
		List<double[]> radar(List<String> filters, double range);

		/** Pixels the top-right column must leave free (status effect icons). */
		int topRightInset();
	}

	public record Piece(String owner, DynamicHudElement element) {
	}

	/** One ability in the bar: its remaining cooldown fraction and whether its costs are affordable. */
	public record AbilitySlot(String owner, DynamicAbility ability, String keyLabel, double cooldown, boolean affordable) {
	}

	public static void paint(Canvas canvas, Source source, int width, int height, List<Piece> pieces,
			List<AbilitySlot> slots) {
		paint(canvas, source, width, height, pieces, slots, null);
	}

	/** Paints with the player's arrangement applied ({@code arranger} null: the AI's layout as declared). */
	public static void paint(Canvas canvas, Source source, int width, int height, List<Piece> pieces,
			List<AbilitySlot> slots, Arranger arranger) {
		Map<DynamicHudAnchor, Integer> cursors = new EnumMap<>(DynamicHudAnchor.class);
		if (arranger == null) {
			if (!slots.isEmpty()) paintBar(canvas, slots, place(DynamicHudAnchor.HOTBAR_RIGHT, barWidth(slots), SLOT, 0, 0,
					width, height, source, cursors, List.of()));
			for (Piece piece : pieces) {
				DynamicHudElement element = piece.element();
				String label = expand(element.label(), piece.owner(), source);
				int[] size = footprint(canvas, element, label, piece.owner(), source);
				HudRect box = place(element.anchor(), size[0], size[1], element.x(), element.y(), width, height, source,
						cursors, List.of());
				draw(canvas, source, piece.owner(), element, label, box.x(), box.y());
			}
			return;
		}
		boolean editing = arranger.editing();
		int count = pieces.size();
		String[] labels = new String[count];
		int[][] sizes = new int[count][];
		HudRect[] placed = new HudRect[count];
		boolean[] hidden = new boolean[count];
		List<HudRect> taken = new ArrayList<>();
		HudRect barPlaced = null;
		boolean barHidden = false;
		if (!slots.isEmpty()) {
			barHidden = arranger.hidden(null);
			barPlaced = arranger.placed(null, barWidth(slots), SLOT, width, height);
			if (barPlaced != null && !barHidden) taken.add(barPlaced);
		}
		for (int i = 0; i < count; i++) {
			Piece piece = pieces.get(i);
			hidden[i] = arranger.hidden(piece);
			if (hidden[i] && !editing) continue;
			labels[i] = expand(piece.element().label(), piece.owner(), source);
			sizes[i] = footprint(canvas, piece.element(), labels[i], piece.owner(), source);
			placed[i] = arranger.placed(piece, sizes[i][0], sizes[i][1], width, height);
			if (placed[i] != null && !hidden[i]) taken.add(placed[i]);
		}
		// Shown pieces first, so pieces visible only while editing never push the real layout around.
		for (int pass = 0; pass < 2; pass++) {
			boolean hiddenPass = pass == 1;
			if (!slots.isEmpty() && barHidden == hiddenPass && (!barHidden || editing)) {
				HudRect box = barPlaced;
				if (box == null) {
					box = place(DynamicHudAnchor.HOTBAR_RIGHT, barWidth(slots), SLOT, 0, 0, width, height, source, cursors,
							taken);
					paintBar(canvas, slots, box);
				} else {
					canvas.pushTransform(box.x(), box.y(), box.w() / (float) barWidth(slots));
					try {
						paintBar(canvas, slots, new HudRect(0, 0, barWidth(slots), SLOT));
					} finally {
						canvas.popTransform();
					}
				}
				if (editing) arranger.drawn(null, box, barWidth(slots), SLOT, barHidden);
			}
			for (int i = 0; i < count; i++) {
				if (sizes[i] == null || hidden[i] != hiddenPass) continue;
				Piece piece = pieces.get(i);
				DynamicHudElement element = piece.element();
				HudRect box = placed[i];
				if (box == null) {
					box = place(element.anchor(), sizes[i][0], sizes[i][1], element.x(), element.y(), width, height, source,
							cursors, taken);
					draw(canvas, source, piece.owner(), element, labels[i], box.x(), box.y());
				} else {
					canvas.pushTransform(box.x(), box.y(), box.w() / (float) sizes[i][0]);
					try {
						draw(canvas, source, piece.owner(), element, labels[i], 0, 0);
					} finally {
						canvas.popTransform();
					}
				}
				if (editing) arranger.drawn(piece, box, sizes[i][0], sizes[i][1], hidden[i]);
			}
		}
	}

	private static int barWidth(List<AbilitySlot> slots) {
		return slots.size() * (SLOT + GAP) - GAP;
	}

	private static void paintBar(Canvas canvas, List<AbilitySlot> slots, HudRect box) {
		int x = box.x();
		for (AbilitySlot slot : slots) {
			drawAbility(canvas, slot, x, box.y());
			x += SLOT + GAP;
		}
	}

	/** Whether a piece is hidden right now because its binding rests (hideAtRest). */
	public static boolean resting(Piece piece, Source source) {
		if (!piece.element().hideAtRest()) return false;
		HudBinding binding = piece.element().binding();
		if (binding != null) return source.atRest(binding, piece.owner());
		for (HudBinding.Placeholder placeholder : HudBinding.placeholders(piece.element().label())) {
			if (!source.atRest(placeholder.binding(), piece.owner())) return false;
		}
		return true;
	}

	/** The box a stacked piece takes at its anchor (offset by the piece's own x/y), stepping past placed boxes. */
	private static HudRect place(DynamicHudAnchor anchor, int w, int h, int offsetX, int offsetY, int width, int height,
			Source source, Map<DynamicHudAnchor, Integer> cursors, List<HudRect> taken) {
		int cx = width / 2;
		int baseX;
		int baseY;
		switch (anchor) {
			case TOP_LEFT -> { baseX = MARGIN; baseY = MARGIN; }
			case TOP -> { baseX = cx; baseY = MARGIN; }
			case TOP_RIGHT -> { baseX = width - MARGIN; baseY = MARGIN + source.topRightInset(); }
			case LEFT -> { baseX = MARGIN; baseY = height / 2 - 30; }
			case RIGHT -> { baseX = width - MARGIN; baseY = height / 2 - 30; }
			case CROSSHAIR -> { baseX = cx; baseY = height / 2 + 12; }
			case BOTTOM_LEFT -> { baseX = MARGIN; baseY = height - MARGIN; }
			case BOTTOM_RIGHT -> { baseX = width - MARGIN; baseY = height - MARGIN; }
			case HOTBAR -> { baseX = cx; baseY = height - 70; }
			case HOTBAR_LEFT -> { baseX = cx - 91 - 29 - MARGIN; baseY = height - 2; }
			case HOTBAR_RIGHT -> { baseX = cx + 91 + 6; baseY = height - 2; }
			default -> throw new IllegalStateException();
		}
		int used = cursors.getOrDefault(anchor, 0);
		int top = anchor.growsUp() ? baseY - used - h : baseY + used;
		int left = switch (anchor.alignment()) {
			case -1 -> baseX;
			case 1 -> baseX - w;
			default -> baseX - w / 2;
		};
		HudRect box = new HudRect(left + offsetX, top + offsetY, w, h);
		if (!taken.isEmpty()) {
			box = HudSnap.clear(box, anchor.growsUp(), taken, height);
			top = box.y() - offsetY;
		}
		cursors.put(anchor, (anchor.growsUp() ? baseY - top : top + h - baseY) + GAP);
		return box;
	}

	static int[] footprint(Canvas canvas, DynamicHudElement element, String label, String owner, Source source) {
		int w = element.bodyWidth();
		int h = element.bodyHeight();
		int labelWidth = label.isEmpty() ? 0 : canvas.textWidth(label);
		return switch (element.kind()) {
			case BAR -> {
				if (element.vertical()) {
					int iconSize = element.icon() == null ? 0 : 9 + GAP;
					yield new int[] {Math.max(w, Math.max(labelWidth, element.icon() == null ? 0 : 9)),
							iconSize + h + (label.isEmpty() ? 0 : LINE)};
				}
				int icon = element.icon() == null ? 0 : iconSize(element) + GAP;
				int row = Math.max(h, element.icon() == null ? 0 : iconSize(element));
				yield new int[] {Math.max(icon + w, labelWidth), row + (label.isEmpty() ? 0 : LINE)};
			}
			case GAUGE, COMPASS, RADAR -> new int[] {Math.max(w, labelWidth), h + (label.isEmpty() ? 0 : LINE)};
			case TIMER, ICON -> {
				String number = element.kind() == DynamicHudKind.TIMER ? timerText(element, owner, source) : "";
				String side = (number + (label.isEmpty() ? "" : (number.isEmpty() ? "" : " ") + label));
				yield new int[] {w + (side.isEmpty() ? 0 : GAP + canvas.textWidth(side)), Math.max(h, 9)};
			}
			case TEXT -> new int[] {labelWidth, 9};
		};
	}

	private static int iconSize(DynamicHudElement element) {
		return Math.max(9, Math.min(16, element.bodyHeight()));
	}

	private static void draw(Canvas canvas, Source source, String owner, DynamicHudElement element, String label,
			int x, int y) {
		switch (element.kind()) {
			case BAR -> drawBar(canvas, source, owner, element, label, x, y);
			case GAUGE -> drawGauge(canvas, source, owner, element, label, x, y);
			case COMPASS -> drawCompass(canvas, source, owner, element, label, x, y);
			case RADAR -> drawRadar(canvas, source, element, label, x, y);
			case TIMER -> drawTimer(canvas, source, owner, element, label, x, y);
			case TEXT -> canvas.text(label, x, y, element.color());
			case ICON -> drawIcon(canvas, source, owner, element, label, x, y);
		}
	}

	private static void drawBar(Canvas canvas, Source source, String owner, DynamicHudElement element, String label,
			int x, int y) {
		double fraction = clamp01(source.fraction(element.binding(), owner, element));
		int w = element.bodyWidth();
		int h = element.bodyHeight();
		if (element.vertical()) {
			int top = y;
			if (element.icon() != null) {
				canvas.texture(element.icon(), x + (w - 9) / 2, top, 9, 9, 0, 0, 1, 1);
				top += 9 + GAP;
			}
			box(canvas, element, x, top, w, h);
			int filled = (int) Math.round(h * fraction);
			if (filled > 0) {
				if (element.texture() != null) {
					canvas.texture(element.texture(), x, top + h - filled, w, filled, 0, (float) (1 - fraction), 1, 1);
				} else {
					canvas.fill(x, top + h - filled, x + w, top + h, element.color());
				}
			}
			segments(canvas, element, x, top, w, h, true);
			if (!label.isEmpty()) canvas.text(label, x + (w - canvas.textWidth(label)) / 2, top + h + 1, 0xFFFFFFFF);
			return;
		}
		int rowTop = y + (label.isEmpty() ? 0 : LINE);
		if (!label.isEmpty()) canvas.text(label, x, y, 0xFFFFFFFF);
		int barX = x;
		int row = h;
		if (element.icon() != null) {
			int icon = iconSize(element);
			row = Math.max(h, icon);
			canvas.texture(element.icon(), x, rowTop + (row - icon) / 2, icon, icon, 0, 0, 1, 1);
			barX += icon + GAP;
		}
		int barY = rowTop + (row - h) / 2;
		box(canvas, element, barX, barY, w, h);
		int filled = (int) Math.round(w * fraction);
		if (filled > 0) {
			if (element.texture() != null) {
				canvas.texture(element.texture(), barX, barY, filled, h, 0, 0, (float) fraction, 1);
			} else {
				canvas.fill(barX, barY, barX + filled, barY + h, element.color());
			}
		}
		segments(canvas, element, barX, barY, w, h, false);
	}

	private static void box(Canvas canvas, DynamicHudElement element, int x, int y, int w, int h) {
		if (element.border() != 0) {
			canvas.fill(x - 1, y - 1, x + w + 1, y, element.border());
			canvas.fill(x - 1, y + h, x + w + 1, y + h + 1, element.border());
			canvas.fill(x - 1, y, x, y + h, element.border());
			canvas.fill(x + w, y, x + w + 1, y + h, element.border());
		}
		if (element.background() != 0) canvas.fill(x, y, x + w, y + h, element.background());
	}

	private static void segments(Canvas canvas, DynamicHudElement element, int x, int y, int w, int h, boolean vertical) {
		int count = element.segments();
		if (count < 2) return;
		int divider = element.border() != 0 ? element.border() : 0xC0000000;
		for (int i = 1; i < count; i++) {
			if (vertical) {
				int at = y + h * i / count;
				canvas.fill(x, at, x + w, at + 1, divider);
			} else {
				int at = x + w * i / count;
				canvas.fill(at, y, at + 1, y + h, divider);
			}
		}
	}

	private static void drawGauge(Canvas canvas, Source source, String owner, DynamicHudElement element, String label,
			int x, int y) {
		int w = element.bodyWidth();
		int size = Math.min(w, element.bodyHeight());
		int left = x + (Math.max(w, label.isEmpty() ? 0 : canvas.textWidth(label)) - size) / 2;
		double fraction = clamp01(source.fraction(element.binding(), owner, element));
		if (element.texture() != null) canvas.texture(element.texture(), left, y, size, size, 0, 0, 1, 1);
		double outer = size / 2.0;
		double inner = Math.max(1, outer - Math.max(2, size / 6.0));
		int track = element.background() != 0 ? element.background() : 0x90000000;
		spans(canvas, left, y, size, inner, -135, 270, track);
		if (fraction > 0) spans(canvas, left, y, size, inner, -135, 270 * fraction, element.color());
		if (element.border() != 0) spans(canvas, left, y, size, outer - 1, 0, 360, element.border());
		double angle = Math.toRadians(-135 + 270 * fraction);
		double cx = left + size / 2.0;
		double cy = y + size / 2.0;
		line(canvas, cx, cy, cx + Math.sin(angle) * (inner - 1), cy - Math.cos(angle) * (inner - 1), 0xFFFFFFFF);
		canvas.fill((int) cx - 1, (int) cy - 1, (int) cx + 1, (int) cy + 1, 0xFFFFFFFF);
		if (element.icon() != null && size >= 28) {
			canvas.texture(element.icon(), (int) cx - 4, (int) cy + 3, 8, 8, 0, 0, 1, 1);
		}
		if (!label.isEmpty()) canvas.text(label, x + (Math.max(w, canvas.textWidth(label)) - canvas.textWidth(label)) / 2,
				y + element.bodyHeight() + 1, 0xFFFFFFFF);
	}

	private static void drawCompass(Canvas canvas, Source source, String owner, DynamicHudElement element, String label,
			int x, int y) {
		int w = element.bodyWidth();
		int h = element.bodyHeight();
		double bearing = source.bearing(element.bind(), owner, element.range());
		double heading = source.heading();
		int textX = x + (Math.max(w, label.isEmpty() ? 0 : canvas.textWidth(label)) - w) / 2;
		if (w >= 2 * h) {
			box(canvas, element, textX, y, w, h);
			if (element.texture() != null) canvas.texture(element.texture(), textX, y, w, h, 0, 0, 1, 1);
			String[] names = {"N", "E", "S", "W"};
			for (int degrees = 0; degrees < 360; degrees += 15) {
				double relative = wrap(degrees - heading);
				if (Math.abs(relative) > 90) continue;
				int at = textX + w / 2 + (int) Math.round(relative / 90.0 * (w / 2.0 - 3));
				if (degrees % 90 == 0) {
					String name = names[degrees / 90];
					canvas.text(name, at - canvas.textWidth(name) / 2 + 1, y + (h - 8) / 2, 0xFFFFFFFF);
				} else {
					canvas.fill(at, y + h - 3, at + 1, y + h, 0xA0FFFFFF);
				}
			}
			if (!Double.isNaN(bearing)) {
				double relative = Math.max(-90, Math.min(90, wrap(bearing - heading)));
				int at = textX + w / 2 + (int) Math.round(relative / 90.0 * (w / 2.0 - 3));
				canvas.fill(at - 2, y, at + 3, y + 1, element.color());
				canvas.fill(at - 1, y + 1, at + 2, y + 2, element.color());
				canvas.fill(at, y + 2, at + 1, y + h, element.color());
			}
		} else {
			int size = Math.min(w, h);
			double r = size / 2.0;
			if (element.background() != 0) spans(canvas, textX, y, size, 0, 0, 360, element.background());
			if (element.texture() != null) canvas.texture(element.texture(), textX, y, size, size, 0, 0, 1, 1);
			spans(canvas, textX, y, size, r - 1, 0, 360, element.border() != 0 ? element.border() : 0xFFA0A0A0);
			double cx = textX + r;
			double cy = y + r;
			double north = Math.toRadians(-heading);
			int nx = (int) Math.round(cx + Math.sin(north) * (r - 4));
			int ny = (int) Math.round(cy - Math.cos(north) * (r - 4));
			canvas.fill(nx - 1, ny - 1, nx + 1, ny + 1, 0xFFFF4040);
			if (Double.isNaN(bearing)) {
				canvas.text("?", (int) cx - 2, (int) cy - 4, 0xFFFFFFFF);
			} else {
				double angle = Math.toRadians(bearing - heading);
				double tipX = cx + Math.sin(angle) * (r - 3);
				double tipY = cy - Math.cos(angle) * (r - 3);
				line(canvas, cx - Math.sin(angle) * (r / 3), cy + Math.cos(angle) * (r / 3), tipX, tipY, element.color());
				double side = angle + Math.PI / 2;
				double baseX = cx + Math.sin(angle) * (r - 8);
				double baseY = cy - Math.cos(angle) * (r - 8);
				line(canvas, baseX + Math.sin(side) * 3, baseY - Math.cos(side) * 3, tipX, tipY, element.color());
				line(canvas, baseX - Math.sin(side) * 3, baseY + Math.cos(side) * 3, tipX, tipY, element.color());
			}
			canvas.fill((int) cx - 1, (int) cy - 1, (int) cx + 1, (int) cy + 1, 0xFFFFFFFF);
		}
		if (!label.isEmpty()) canvas.text(label, x + (Math.max(w, canvas.textWidth(label)) - canvas.textWidth(label)) / 2,
				y + h + 1, 0xFFFFFFFF);
	}

	private static void drawRadar(Canvas canvas, Source source, DynamicHudElement element, String label, int x, int y) {
		int w = element.bodyWidth();
		int size = Math.min(w, element.bodyHeight());
		int left = x + (Math.max(w, label.isEmpty() ? 0 : canvas.textWidth(label)) - size) / 2;
		double r = size / 2.0;
		spans(canvas, left, y, size, 0, 0, 360, element.background() != 0 ? element.background() : 0x90000000);
		if (element.texture() != null) canvas.texture(element.texture(), left, y, size, size, 0, 0, 1, 1);
		spans(canvas, left, y, size, r - 1, 0, 360, element.border() != 0 ? element.border() : 0xFF55AA55);
		spans(canvas, left + size / 4, y + size / 4, size / 2, size / 4.0 - 1, 0, 360, 0x4055AA55);
		double cx = left + r;
		double cy = y + r;
		double range = element.range() > 0 ? element.range() : 32;
		double heading = Math.toRadians(source.heading());
		double sin = Math.sin(heading);
		double cos = Math.cos(heading);
		double scale = (r - 2) / range;
		for (double[] dot : source.radar(DynamicHudElement.radarFilters(element.bind()), range)) {
			double right = dot[0] * cos + dot[1] * sin;
			double forward = dot[0] * sin - dot[1] * cos;
			double px = right * scale;
			double py = -forward * scale;
			if (px * px + py * py > (r - 2) * (r - 2)) continue;
			int dx = (int) Math.round(cx + px);
			int dy = (int) Math.round(cy + py);
			canvas.fill(dx - 1, dy - 1, dx + 1, dy + 1, (int) dot[2]);
		}
		canvas.fill((int) cx - 1, (int) cy - 1, (int) cx + 1, (int) cy + 1, 0xFFFFFFFF);
		canvas.fill((int) cx - 0, (int) cy - 3, (int) cx + 1, (int) cy - 1, 0xFFFFFFFF);
		if (!label.isEmpty()) canvas.text(label, x + (Math.max(w, canvas.textWidth(label)) - canvas.textWidth(label)) / 2,
				y + element.bodyHeight() + 1, 0xFFFFFFFF);
	}

	private static String timerText(DynamicHudElement element, String owner, Source source) {
		double seconds = source.number(element.binding(), owner);
		if (Double.isNaN(seconds)) return "";
		if (seconds >= 60) return (int) (seconds / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", (int) seconds % 60);
		return HudBinding.format(Math.ceil(seconds * 10) / 10.0, seconds < 10 ? 1 : 0) + "s";
	}

	private static void drawTimer(Canvas canvas, Source source, String owner, DynamicHudElement element, String label,
			int x, int y) {
		int size = Math.min(element.bodyWidth(), element.bodyHeight());
		double fraction = clamp01(source.fraction(element.binding(), owner, element));
		if (element.icon() != null) {
			canvas.texture(element.icon(), x, y, size, size, 0, 0, 1, 1);
			if (fraction > 0) spans(canvas, x, y, size, 0, 360 * (1 - fraction), 360 * fraction, 0x90000000);
		} else {
			spans(canvas, x, y, size, 0, 0, 360, element.background() != 0 ? element.background() : 0x90000000);
			if (fraction > 0) spans(canvas, x, y, size, 0, 360 * (1 - fraction), 360 * fraction, element.color());
			if (element.border() != 0) spans(canvas, x, y, size, size / 2.0 - 1, 0, 360, element.border());
		}
		String number = timerText(element, owner, source);
		String side = number + (label.isEmpty() ? "" : (number.isEmpty() ? "" : " ") + label);
		if (!side.isEmpty()) canvas.text(side, x + size + GAP, y + (Math.max(size, 9) - 8) / 2, 0xFFFFFFFF);
	}

	private static void drawIcon(Canvas canvas, Source source, String owner, DynamicHudElement element, String label,
			int x, int y) {
		int w = element.bodyWidth();
		int h = element.bodyHeight();
		if (element.background() != 0) canvas.fill(x, y, x + w, y + h, element.background());
		if (element.icon() != null) canvas.texture(element.icon(), x, y, w, h, 0, 0, 1, 1);
		else canvas.contentIcon(owner, x + (w - 16) / 2, y + (h - 16) / 2);
		HudBinding binding = element.binding();
		if (binding != null) {
			double number = source.number(binding, owner);
			if (!Double.isNaN(number)) {
				String text = HudBinding.format(number, -1);
				canvas.text(text, x + w - canvas.textWidth(text) + 1, y + h - 8, element.color());
			}
		}
		if (!label.isEmpty()) canvas.text(label, x + w + GAP, y + (Math.max(h, 9) - 8) / 2, 0xFFFFFFFF);
	}

	private static void drawAbility(Canvas canvas, AbilitySlot slot, int x, int y) {
		canvas.fill(x, y, x + SLOT, y + SLOT, 0xFF373737);
		canvas.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xC0101010);
		if (slot.ability().icon() != null) canvas.texture(slot.ability().icon(), x + 1, y + 1, 16, 16, 0, 0, 1, 1);
		else canvas.contentIcon(slot.owner(), x + 1, y + 1);
		if (slot.cooldown() > 0) {
			spans(canvas, x + 1, y + 1, 16, 0, 360 * (1 - slot.cooldown()), 360 * slot.cooldown(), 0xB0000000, true);
		}
		if (!slot.affordable()) canvas.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x60FF2020);
		if (!slot.keyLabel().isEmpty()) {
			String key = slot.keyLabel();
			canvas.text(key, x + SLOT - canvas.textWidth(key), y + SLOT - 8, slot.affordable() ? 0xFFFFFFFF : 0xFFFF8080);
		}
	}

	/** Expands {binding} placeholders with live values. */
	public static String expand(String template, String owner, Source source) {
		List<HudBinding.Placeholder> placeholders;
		try {
			placeholders = HudBinding.placeholders(template);
		} catch (IllegalArgumentException invalid) {
			return template;
		}
		if (placeholders.isEmpty()) return template;
		StringBuilder text = new StringBuilder();
		int at = 0;
		for (HudBinding.Placeholder placeholder : placeholders) {
			text.append(template, at, placeholder.start());
			HudBinding binding = placeholder.binding();
			if (binding.source() == HudBinding.Source.TEXT) {
				text.append(source.text(DynamicAbilitySpec.qualify(owner, binding.argument())));
			} else {
				text.append(HudBinding.format(source.number(binding, owner), placeholder.decimals()));
			}
			at = placeholder.end();
		}
		return text.append(template.substring(at)).toString();
	}

	private static double clamp01(double value) {
		return Double.isNaN(value) ? 0 : Math.max(0, Math.min(1, value));
	}

	private static double wrap(double degrees) {
		double wrapped = degrees % 360;
		if (wrapped > 180) wrapped -= 360;
		if (wrapped < -180) wrapped += 360;
		return wrapped;
	}

	private static void line(Canvas canvas, double x0, double y0, double x1, double y1, int argb) {
		int steps = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
		int lastX = Integer.MIN_VALUE;
		int lastY = Integer.MIN_VALUE;
		for (int i = 0; i <= steps; i++) {
			double t = steps == 0 ? 0 : (double) i / steps;
			int px = (int) Math.floor(x0 + (x1 - x0) * t);
			int py = (int) Math.floor(y0 + (y1 - y0) * t);
			if (px == lastX && py == lastY) continue;
			canvas.fill(px, py, px + 1, py + 1, argb);
			lastX = px;
			lastY = py;
		}
	}

	private static void spans(Canvas canvas, int x, int y, int size, double inner, double start, double sweep, int argb) {
		spans(canvas, x, y, size, inner, start, sweep, argb, false);
	}

	/**
	 * Fills the pixels of a {@code size} square whose centre lies within the disc, at least {@code inner} from the
	 * centre, and within {@code sweep} degrees clockwise from {@code start} (0 = up). Cached as row spans; with
	 * {@code square} the whole square is the shape (icon sweeps) instead of the disc.
	 */
	static void spans(Canvas canvas, int x, int y, int size, double inner, double start, double sweep, int argb,
			boolean square) {
		if (size <= 0 || sweep <= 0) return;
		int startQ = (int) Math.round(((start % 360) + 360) % 360 * 4);
		int sweepQ = (int) Math.round(Math.min(360, sweep) * 4);
		int innerQ = (int) Math.round(inner * 4);
		long key = ((long) size << 48) ^ ((long) innerQ << 34) ^ ((long) startQ << 20) ^ ((long) sweepQ << 1)
				^ (square ? 1 : 0);
		short[] runs;
		synchronized (SPANS) {
			runs = SPANS.get(key);
			if (runs == null) {
				runs = computeSpans(size, innerQ / 4.0, startQ / 4.0, sweepQ / 4.0, square);
				SPANS.put(key, runs);
			}
		}
		for (int i = 0; i < runs.length; i += 3) canvas.fill(x + runs[i + 1], y + runs[i], x + runs[i + 2], y + runs[i] + 1, argb);
	}

	static short[] computeSpans(int size, double inner, double start, double sweep, boolean square) {
		short[] runs = new short[size * 12];
		int count = 0;
		double c = size / 2.0;
		double outer2 = c * c;
		double inner2 = inner * inner;
		for (int row = 0; row < size; row++) {
			int runStart = -1;
			for (int column = 0; column <= size; column++) {
				boolean inside = false;
				if (column < size) {
					double dx = column + 0.5 - c;
					double dy = row + 0.5 - c;
					double d2 = dx * dx + dy * dy;
					if ((square || d2 <= outer2) && d2 >= inner2) {
						if (sweep >= 360) inside = true;
						else {
							double angle = Math.toDegrees(Math.atan2(dx, -dy));
							double from = ((angle - start) % 360 + 360) % 360;
							inside = from <= sweep;
						}
					}
				}
				if (inside && runStart < 0) runStart = column;
				if (!inside && runStart >= 0) {
					if (count + 3 > runs.length) runs = java.util.Arrays.copyOf(runs, runs.length * 2);
					runs[count++] = (short) row;
					runs[count++] = (short) runStart;
					runs[count++] = (short) column;
					runStart = -1;
				}
			}
		}
		return java.util.Arrays.copyOf(runs, count);
	}
}
