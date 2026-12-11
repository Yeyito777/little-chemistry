package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.ability.DynamicMeter;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationStateChannel;
import com.yeyito.littlechemistry.content.DynamicWorkstationUi;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.screen.DynamicBook;
import com.yeyito.littlechemistry.screen.DynamicDisplay;
import com.yeyito.littlechemistry.screen.DynamicScreen;
import com.yeyito.littlechemistry.screen.DynamicScreenSpec;
import com.yeyito.littlechemistry.screen.DynamicWidget;
import com.yeyito.littlechemistry.screen.ScreenBinding;
import com.yeyito.littlechemistry.screen.ScreenTheme;
import com.yeyito.littlechemistry.screen.WidgetPainter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renders an invention's screens (each tab), workstation widgets, world displays (front view beside the host), and
 * book pages through the same {@link WidgetPainter} the game uses, with sample values and an approximate font.
 */
public final class ScreenPreview {
	static final int SCALE = 2;
	private static final int MARGIN = 8;
	private static final int BOOK_TEXT_WIDTH = 114;
	private static final int BOOK_LINES = 14;

	private ScreenPreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		DynamicScreenSpec spec = content.screens();
		Map<String, DynamicTextureSpec> textures = spec == null ? Map.of() : spec.textures();
		Samples samples = new Samples(content);
		// The look the content will get: its own choice, else the host's default for new screens.
		ScreenTheme theme = spec == null ? ScreenTheme.named(ScreenTheme.defaultForNew()) : spec.withDefaultTheme().look();
		List<PreviewImage> screens = new ArrayList<>();
		if (spec != null) {
			for (DynamicScreen screen : spec.screens()) {
				List<String> tabs = tabs(screen.widgets());
				if (tabs.isEmpty()) tabs = java.util.Collections.singletonList(null);
				for (String tab : tabs) {
					screens.add(screen(screen, textures, theme, samples, tab, "screen '" + screen.id() + "' "
							+ screen.width() + "x" + screen.height() + (tab == null ? "" : " / tab " + tab)
							+ (screen.openOnUse() ? " / opens on use" : "")));
				}
			}
		}
		DynamicWorkstationUi ui = content.workstation() == null ? null : content.workstation().ui();
		if (ui != null && !ui.widgets().isEmpty()) {
			List<String> tabs = tabs(ui.widgets());
			if (tabs.isEmpty()) tabs = java.util.Collections.singletonList(null);
			for (String tab : tabs) screens.add(workstation(content, ui, textures, theme, samples, tab));
		}
		if (!screens.isEmpty()) {
			PreviewImage.grid(screens, screens.size() > 2 ? 2 : 1).writePng(directory.resolve("screens.png"));
			sheets.add(new ContentPreview.Sheet("screens.png", "each screen at 2x in GUI pixels (one picture per tab), "
					+ "and workstation widgets over their panel, drawn by the game's widget painter with sample values "
					+ "(meters at 70%, sliders and bars at 60%, toggles on, list row 0 selected); every widget regardless "
					+ "of `when`. Item slots and buttons approximate vanilla sprites; the text font is approximate"));
		}
		if (spec != null && !spec.displays().isEmpty()) {
			List<PreviewImage> displays = new ArrayList<>();
			for (int index = 0; index < spec.displays().size(); index++) {
				displays.add(display(content, spec.displays().get(index), index, textures, samples));
			}
			PreviewImage.grid(displays, displays.size() > 1 ? 2 : 1).writePng(directory.resolve("displays.png"));
			sheets.add(new ContentPreview.Sheet("displays.png", "each world display seen from the host's front (+z) at "
					+ "night, with the host outlined (block or entity box) and a one-block grid; sample values; facing, "
					+ "glow, and depth are in the caption. Text size follows the game (0.025 blocks per text pixel x "
					+ "scale); the font is approximate"));
		}
		if (spec != null && spec.book() != null) {
			book(spec.book()).writePng(directory.resolve("book.png"));
			sheets.add(new ContentPreview.Sheet("book.png", "the written book's pages as the reader shows them (114 "
					+ "text pixels wide, 14 lines); a caption flags pages that likely run past the 14th line"));
		}
		return sheets;
	}

	private static List<String> tabs(List<DynamicWidget> widgets) {
		Set<String> tabs = new LinkedHashSet<>();
		for (DynamicWidget widget : widgets) {
			if (widget.kind() != DynamicWidget.Kind.TABS) continue;
			for (String option : widget.options()) tabs.add(option.substring(0, option.indexOf(':')));
		}
		return new ArrayList<>(tabs);
	}

	static PreviewImage screen(DynamicScreen screen, Map<String, DynamicTextureSpec> textures, ScreenTheme theme,
			Samples samples, String tab, String caption) {
		PreviewImage image = panel(screen.width(), screen.height());
		Canvas canvas = new Canvas(image, MARGIN, MARGIN);
		WidgetPainter.frame(canvas, screen, textures, theme);
		WidgetPainter.paint(canvas, screen.widgets(), textures,
				new SampleState(samples, tab, screen.widgets(), screen.background(), theme));
		outline(canvas, inTab(screenBoxes(screen, samples), tab));
		image.label(caption, 6, image.height() - PreviewImage.labelHeight() - 4);
		return image;
	}

	private static PreviewImage workstation(GeneratedContentSpec content, DynamicWorkstationUi ui,
			Map<String, DynamicTextureSpec> textures, ScreenTheme theme, Samples samples, String tab) {
		PreviewImage image = panel(ui.width(), ui.height());
		Canvas canvas = new Canvas(image, MARGIN, MARGIN);
		canvas.fill(0, 0, ui.width(), ui.height(),
				ScreenTheme.pick(argb(ui.backgroundColor()), WidgetPainter.LIGHT_BACKDROP, theme.panel()));
		WidgetPainter.outline(canvas, 0, 0, ui.width(), ui.height(), theme.edge());
		WidgetPainter.paint(canvas, ui.widgets(), textures,
				new SampleState(samples, tab, ui.widgets(), argb(ui.backgroundColor()), theme));
		// Slots draw over the widgets, as in the game.
		for (DynamicWorkstationSlot slot : content.workstation().slots()) WidgetPainter.slot(canvas, slot.x() - 1, slot.y() - 1, theme);
		for (var label : ui.labels()) {
			int color = ScreenTheme.pick(argb(label.color()), WidgetPainter.DEFAULT_TEXT, theme.text());
			int line = 0;
			for (String text : label.text().split("\n", -1)) {
				canvas.text(text, label.x(), label.y() + line++ * WidgetPainter.LINE, color, label.shadow(), 1);
			}
		}
		if (ui.playerInventoryX() >= 0) {
			for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) {
				WidgetPainter.slot(canvas, ui.playerInventoryX() - 1 + column * 18, ui.playerInventoryY() - 1 + row * 18, theme);
			}
			for (int column = 0; column < 9; column++) {
				WidgetPainter.slot(canvas, ui.playerInventoryX() - 1 + column * 18, ui.playerInventoryY() + 57, theme);
			}
		}
		outline(canvas, inTab(workstationBoxes(content, samples), tab));
		image.label("workstation widgets " + ui.width() + "x" + ui.height() + (tab == null ? "" : " / tab " + tab)
				+ " (legacy gauges and buttons not drawn)", 6, image.height() - PreviewImage.labelHeight() - 4);
		return image;
	}

	// ---- label text at its longest, and what it runs into ----

	/** A label's longest text: its sample, else the template with every value at its widest. */
	static String labelText(DynamicWidget label, Samples samples) {
		if (label.sample() != null) return label.sample();
		String template = label.text() == null ? "" : label.text();
		List<ScreenBinding.Placeholder> placeholders;
		try {
			placeholders = ScreenBinding.placeholders(template);
		} catch (IllegalArgumentException invalid) {
			return template;
		}
		StringBuilder text = new StringBuilder();
		int at = 0;
		for (ScreenBinding.Placeholder placeholder : placeholders) {
			text.append(template, at, placeholder.start());
			String raw = samples.worst(placeholder.binding());
			if (placeholder.decimals() >= 0) {
				double number = ScreenBinding.number(raw);
				text.append(Double.isNaN(number) ? "-99999" + (placeholder.decimals() > 0
						? "." + "9".repeat(placeholder.decimals()) : "") : ScreenBinding.format(number, placeholder.decimals()));
			} else {
				text.append(ScreenBinding.display(raw));
			}
			at = placeholder.end();
		}
		return text.append(template, at, template.length()).toString();
	}

	/** Something text may not run into: a label at its longest, a slot, a button, the inventory. */
	record Box(String name, int x0, int y0, int x1, int y1, String tab, String when, boolean text) {
		boolean overlaps(Box other) {
			return x0 < other.x1 && other.x0 < x1 && y0 < other.y1 && other.y0 < y1;
		}

		boolean together(Box other) {
			if (tab != null && other.tab != null && !tab.equals(other.tab)) return false;
			return when == null || other.when == null || when.equals(other.when);
		}
	}

	static Box labelBox(DynamicWidget w, Samples samples, String name) {
		List<String> lines = WidgetPainter.labelLines(w, labelText(w, samples), Font::width, (text, width) -> {
			List<String> wrapped = Font.wrap(text, width);
			return wrapped.isEmpty() ? List.of("") : wrapped;
		});
		int scale = w.scale();
		int widest = 0;
		for (String line : lines) widest = Math.max(widest, Font.width(line) * scale);
		if (widest == 0) return null;
		int x0 = switch (w.align()) {
			case LEFT -> w.x();
			case CENTER -> w.width() > 0 ? w.x() + (w.width() - widest) / 2 : w.x() - widest / 2;
			case RIGHT -> w.width() > 0 ? w.x() + w.width() - widest : w.x() - widest;
		};
		return new Box(name, x0, w.y(), x0 + widest, w.y() + lines.size() * WidgetPainter.LINE * scale - 1, w.tab(),
				w.when(), true);
	}

	/** Pairs of boxes where text runs into other text, a slot, a button, or the inventory. */
	static List<Box[]> collisions(List<Box> boxes) {
		List<Box[]> found = new ArrayList<>();
		for (int i = 0; i < boxes.size(); i++) for (int j = i + 1; j < boxes.size(); j++) {
			Box a = boxes.get(i);
			Box b = boxes.get(j);
			if ((a.text() || b.text()) && a.together(b) && a.overlaps(b)) found.add(a.text() ? new Box[] {a, b} : new Box[] {b, a});
		}
		return found;
	}

	static List<Box> screenBoxes(DynamicScreen screen, Samples samples) {
		List<Box> boxes = new ArrayList<>();
		for (DynamicWidget w : screen.widgets()) widgetBox(w, samples, boxes);
		if (screen.playerInventoryX() >= 0) {
			boxes.add(new Box("the player inventory", screen.playerInventoryX(), screen.playerInventoryY(),
					screen.playerInventoryX() + 162, screen.playerInventoryY() + 76, null, null, false));
		}
		return boxes;
	}

	static List<Box> workstationBoxes(GeneratedContentSpec content, Samples samples) {
		DynamicWorkstationUi ui = content.workstation().ui();
		List<Box> boxes = new ArrayList<>();
		for (DynamicWidget w : ui.widgets()) widgetBox(w, samples, boxes);
		for (var label : ui.labels()) {
			String[] lines = label.text().split("\n", -1);
			int widest = 0;
			for (String line : lines) widest = Math.max(widest, Font.width(line));
			if (widest > 0) boxes.add(new Box("label '" + label.id() + "'", label.x(), label.y(), label.x() + widest,
					label.y() + lines.length * WidgetPainter.LINE - 1, null, null, true));
		}
		for (DynamicWorkstationSlot slot : content.workstation().slots()) {
			boxes.add(new Box("slot '" + slot.id() + "'", slot.x(), slot.y(), slot.x() + 16, slot.y() + 16, null, null, false));
		}
		for (var button : ui.buttons()) {
			boxes.add(new Box("button '" + button.id() + "'", button.x(), button.y(), button.x() + button.width(),
					button.y() + button.height(), null, null, false));
		}
		if (ui.playerInventoryX() >= 0) {
			boxes.add(new Box("the player inventory", ui.playerInventoryX(), ui.playerInventoryY(),
					ui.playerInventoryX() + 162, ui.playerInventoryY() + 76, null, null, false));
		}
		return boxes;
	}

	private static void widgetBox(DynamicWidget w, Samples samples, List<Box> boxes) {
		String name = w.id() != null ? "widget '" + w.id() + "'"
				: w.kind().serializedName() + " at " + w.x() + "," + w.y();
		if (w.kind() == DynamicWidget.Kind.LABEL) {
			Box box = labelBox(w, samples, "label \"" + w.text() + "\" at " + w.x() + "," + w.y());
			if (box != null) boxes.add(box);
		} else if (w.kind() == DynamicWidget.Kind.SLOT || w.kind() == DynamicWidget.Kind.BUTTON) {
			boxes.add(new Box(name, w.x(), w.y(), w.x() + w.effectiveWidth(), w.y() + w.effectiveHeight(), w.tab(),
					w.when(), false));
		}
	}

	/**
	 * Verify problems for text that runs into other text, slots, buttons or the inventory at its longest: labels show
	 * their {@code withSample} text, else each value at its widest (unknown text as 16 W's).
	 */
	public static List<String> textCollisions(GeneratedContentSpec content) {
		Samples samples = new Samples(content);
		List<String> problems = new ArrayList<>();
		if (content.screens() != null) {
			for (DynamicScreen screen : content.screens().screens()) {
				for (Box[] pair : collisions(screenBoxes(screen, samples))) {
					problems.add(collision("Screen '" + screen.id() + "'", pair));
				}
			}
		}
		if (content.workstation() != null && content.workstation().ui() != null) {
			for (Box[] pair : collisions(workstationBoxes(content, samples))) problems.add(collision("Workstation screen", pair));
		}
		return problems;
	}

	private static String collision(String where, Box[] pair) {
		return where + ": " + pair[0].name() + " runs into " + pair[1].name() + " at its longest (" + (pair[0].x1() - pair[0].x0())
				+ " px wide; see the red boxes in preview/screens.png). Move it, or bound it with withWidth(w) (wraps; "
				+ "add withEllipsis() to keep one line cut with ...), and give withSample(\"...\") the longest text it "
				+ "really shows (unknown values preview as 16 W's)";
	}

	private static void outline(Canvas canvas, List<Box> boxes) {
		for (Box[] pair : collisions(boxes)) {
			for (Box box : pair) {
				WidgetPainter.outline(canvas, box.x0() - 1, box.y0() - 1, box.x1() - box.x0() + 2, box.y1() - box.y0() + 2,
						0xFFFF2020);
			}
		}
	}

	private static List<Box> inTab(List<Box> boxes, String tab) {
		if (tab == null) return boxes;
		List<Box> shown = new ArrayList<>();
		for (Box box : boxes) if (box.tab() == null || box.tab().equals(tab)) shown.add(box);
		return shown;
	}

	private static PreviewImage panel(int width, int height) {
		return new PreviewImage(Math.max(width + MARGIN * 2, 200) * SCALE,
				(height + MARGIN * 2) * SCALE + PreviewImage.labelHeight() + 8, 0xFF2A2A2A);
	}

	private static int argb(String rgba) {
		try {
			long value = Long.parseUnsignedLong(rgba, 16);
			return (int) (value & 0xFFL) << 24 | (int) (value >>> 8);
		} catch (RuntimeException invalid) {
			return 0xFFC6C6C6;
		}
	}

	// ---- displays ----

	private static PreviewImage display(GeneratedContentSpec content, DynamicDisplay display, int index,
			Map<String, DynamicTextureSpec> textures, Samples samples) {
		boolean entity = content.entity() != null;
		float hostWidth = entity ? content.entity().width() : 1;
		float hostHeight = entity ? content.entity().height() : 1;
		float originY = entity ? 0 : 0.5F;
		// The display's rectangle in host-front coordinates (x right, y up, blocks; host bottom-centre at 0,0).
		float width;
		float height;
		List<String> lines = null;
		int textWidth = 0;
		float textScale = 0.025F * display.scale();
		if (display.kind() == DynamicDisplay.Kind.TEXT) {
			String text = ScreenBinding.expand(display.text(), samples::value);
			lines = new ArrayList<>();
			for (String paragraph : text.split("\n", -1)) lines.addAll(Font.wrap(paragraph, display.lineWidth()));
			for (String line : lines) textWidth = Math.max(textWidth, Font.width(line));
			width = (textWidth + 3) * textScale;
			height = (lines.size() * 10 + 2) * textScale;
		} else {
			width = display.width();
			height = display.height();
		}
		float centreX = (float) display.x();
		float centreY = originY + (float) display.y();
		float minX = Math.min(-hostWidth / 2, centreX - width / 2) - 0.75F;
		float maxX = Math.max(hostWidth / 2, centreX + width / 2) + 0.75F;
		float minY = Math.min(0, centreY - height / 2) - 0.5F;
		float maxY = Math.max(hostHeight, centreY + height / 2) + 0.5F;
		int pixelsPerBlock = (int) Math.max(24, Math.min(160, Math.min(640 / (maxX - minX), 480 / (maxY - minY))));
		int imageWidth = Math.max(260, (int) ((maxX - minX) * pixelsPerBlock));
		int imageHeight = (int) ((maxY - minY) * pixelsPerBlock) + PreviewImage.labelHeight() * 2 + 12;
		PreviewImage image = new PreviewImage(imageWidth, imageHeight, 0xFF0B1022);
		float viewLeft = minX - (imageWidth / (float) pixelsPerBlock - (maxX - minX)) / 2;
		java.util.function.DoubleUnaryOperator px = x -> (x - viewLeft) * pixelsPerBlock;
		java.util.function.DoubleUnaryOperator py = y -> (maxY - y) * pixelsPerBlock;
		for (int gx = (int) Math.floor(viewLeft); gx <= maxX + 1; gx++) {
			image.fill((int) px.applyAsDouble(gx), 0, 1, (int) ((maxY - minY) * pixelsPerBlock), 0xFF161D36);
		}
		for (int gy = (int) Math.floor(minY); gy <= maxY; gy++) {
			image.fill(0, (int) py.applyAsDouble(gy), imageWidth, 1, 0xFF161D36);
		}
		image.fill(0, (int) py.applyAsDouble(0), imageWidth, (int) (-minY * pixelsPerBlock), 0xFF1B2A14);
		int hostLeft = (int) px.applyAsDouble(-hostWidth / 2);
		int hostTop = (int) py.applyAsDouble(hostHeight);
		int hostRight = (int) px.applyAsDouble(hostWidth / 2);
		int hostBottom = (int) py.applyAsDouble(0);
		image.fill(hostLeft, hostTop, hostRight - hostLeft, hostBottom - hostTop, 0xFF3A3A44);
		strokeRect(image, hostLeft, hostTop, hostRight - hostLeft, hostBottom - hostTop, 0xFF9090A0);
		int left = (int) px.applyAsDouble(centreX - width / 2);
		int top = (int) py.applyAsDouble(centreY + height / 2);
		if (lines != null) {
			float pixel = textScale * pixelsPerBlock;
			if ((display.background() >>> 24) != 0) {
				blendRect(image, left, top, (int) Math.ceil(width * pixelsPerBlock), (int) Math.ceil(height * pixelsPerBlock),
						display.background());
			}
			float y = top + 2 * pixel;
			for (String line : lines) {
				int lineWidth = Font.width(line);
				float x = left + 2 * pixel + switch (display.align()) {
					case LEFT -> 0;
					case RIGHT -> (textWidth - lineWidth) * pixel;
					case CENTER -> (textWidth - lineWidth) / 2.0F * pixel;
				};
				if (display.shadow()) Font.draw(image, line, x + pixel, y + pixel, pixel, shadow(display.color()));
				Font.draw(image, line, x, y, pixel, display.color());
				y += 10 * pixel;
			}
		} else {
			DynamicTextureSpec texture = textures.get(display.frames().get(0));
			if (texture != null) {
				blitTexture(image, texture, left, top, (int) (width * pixelsPerBlock), (int) (height * pixelsPerBlock),
						display.color());
			}
		}
		String facing = switch (display.facing()) {
			case BILLBOARD -> "billboard (turns to the viewer)";
			case VERTICAL -> "vertical (turns around y)";
			case FIXED -> "fixed yaw " + fmt(display.yaw()) + " pitch " + fmt(display.pitch());
		};
		image.label("display " + index + ": " + display.kind().name().toLowerCase(java.util.Locale.ROOT) + ", "
				+ facing, 6, imageHeight - PreviewImage.labelHeight() * 2 - 8);
		image.label("at " + fmt(display.x()) + "," + fmt(display.y()) + "," + fmt(display.z()) + (display.glow() ? ", glow" : "")
				+ (display.seeThrough() ? ", see-through" : "") + ", range " + display.range()
				+ (display.frames().size() > 1 ? ", " + display.frames().size() + " frames" : "")
				+ (display.when() != null ? ", when " + display.when() : ""), 6, imageHeight - PreviewImage.labelHeight() - 4);
		return image;
	}

	private static String fmt(double value) {
		return ScreenBinding.format(value, -1);
	}

	private static int shadow(int argb) {
		return (argb & 0xFF000000) | ((argb >> 2) & 0x3F3F3F);
	}

	private static void strokeRect(PreviewImage image, int x, int y, int width, int height, int rgb) {
		image.fill(x, y, width, 1, rgb);
		image.fill(x, y + height - 1, width, 1, rgb);
		image.fill(x, y, 1, height, rgb);
		image.fill(x + width - 1, y, 1, height, rgb);
	}

	static void blendRect(PreviewImage image, int x0, int y0, int width, int height, int argb) {
		int alpha = argb >>> 24;
		if (alpha == 0) return;
		for (int y = Math.max(0, y0); y < Math.min(image.height(), y0 + height); y++) {
			for (int x = Math.max(0, x0); x < Math.min(image.width(), x0 + width); x++) {
				image.set(x, y, alpha == 255 ? argb : PreviewImage.blend(image.get(x, y), argb, alpha));
			}
		}
	}

	private static void blitTexture(PreviewImage image, DynamicTextureSpec texture, int x0, int y0, int width, int height,
			int tint) {
		int[] argb = texture.argb();
		for (int y = 0; y < height; y++) {
			int ty = Math.min(texture.height() - 1, y * texture.height() / Math.max(1, height));
			for (int x = 0; x < width; x++) {
				int tx = Math.min(texture.width() - 1, x * texture.width() / Math.max(1, width));
				int color = multiply(argb[ty * texture.width() + tx], tint);
				blendRect(image, x0 + x, y0 + y, 1, 1, color);
			}
		}
	}

	private static int multiply(int a, int b) {
		int alpha = (a >>> 24) * (b >>> 24) / 255;
		int red = (a >> 16 & 255) * (b >> 16 & 255) / 255;
		int green = (a >> 8 & 255) * (b >> 8 & 255) / 255;
		int blue = (a & 255) * (b & 255) / 255;
		return alpha << 24 | red << 16 | green << 8 | blue;
	}

	// ---- book ----

	private static PreviewImage book(DynamicBook book) {
		List<PreviewImage> pages = new ArrayList<>();
		int shown = Math.min(book.pages().size(), 12);
		for (int index = 0; index < shown; index++) {
			int width = 146 * SCALE;
			int height = 180 * SCALE + PreviewImage.labelHeight() + 8;
			PreviewImage page = new PreviewImage(width, height, 0xFF2A2A2A);
			page.fill(0, 0, width, 180 * SCALE, 0xFFF3E7C4);
			strokeRect(page, 0, 0, width, 180 * SCALE, 0xFF7A5A2A);
			String header = "Page " + (index + 1) + " of " + book.pages().size();
			Font.draw(page, header, (146 - 16 - Font.width(header)) * SCALE, 16 * SCALE, SCALE, 0xFF000000);
			List<String> lines = new ArrayList<>();
			for (String paragraph : book.pages().get(index).split("\n", -1)) lines.addAll(Font.wrap(paragraph, BOOK_TEXT_WIDTH));
			for (int line = 0; line < Math.min(lines.size(), BOOK_LINES); line++) {
				Font.draw(page, lines.get(line), 18 * SCALE, (32 + line * 9) * SCALE, SCALE, 0xFF000000);
			}
			String caption = "\"" + book.title() + "\" p" + (index + 1);
			if (lines.size() > BOOK_LINES) caption += ": ~" + (lines.size() - BOOK_LINES) + " lines cut";
			page.label(caption, 4, height - PreviewImage.labelHeight() - 4);
			pages.add(page);
		}
		return PreviewImage.grid(pages, Math.min(4, pages.size()));
	}

	// ---- painting ----

	/** GUI-pixel drawing at {@link #SCALE} with an origin offset, alpha blending, and the approximate font. */
	static final class Canvas implements WidgetPainter.Canvas {
		private final PreviewImage image;
		private final int originX;
		private final int originY;

		Canvas(PreviewImage image, int originX, int originY) {
			this.image = image;
			this.originX = originX;
			this.originY = originY;
		}

		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
			if (x1 <= x0 || y1 <= y0) return;
			blendRect(image, (x0 + originX) * SCALE, (y0 + originY) * SCALE, (x1 - x0) * SCALE, (y1 - y0) * SCALE, argb);
		}

		@Override
		public void text(String text, int x, int y, int argb, boolean shadow, int scale) {
			float pixel = SCALE * scale;
			float left = (x + originX) * SCALE;
			float top = (y + originY) * SCALE;
			if (shadow) Font.draw(image, text, left + pixel, top + pixel, pixel, shadow(argb));
			Font.draw(image, text, left, top, pixel, argb);
		}

		@Override
		public int textWidth(String text) {
			return Font.width(text);
		}

		@Override
		public void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1,
				float v1) {
			int[] argb = texture.argb();
			int pixelsWide = width * SCALE;
			int pixelsHigh = height * SCALE;
			for (int py = 0; py < pixelsHigh; py++) {
				float v = v0 + (py + 0.5F) / pixelsHigh * (v1 - v0);
				int ty = Math.min(texture.height() - 1, Math.max(0, (int) (v * texture.height())));
				for (int px = 0; px < pixelsWide; px++) {
					float u = u0 + (px + 0.5F) / pixelsWide * (u1 - u0);
					int tx = Math.min(texture.width() - 1, Math.max(0, (int) (u * texture.width())));
					blendRect(image, (x + originX) * SCALE + px, (y + originY) * SCALE + py, 1, 1,
							argb[ty * texture.width() + tx]);
				}
			}
		}

		@Override
		public void item(String itemId, int x, int y, int scale) {
			DynamicContentDefinition other = DynamicContentCatalog.find(itemId);
			int size = 16 * scale;
			if (other != null && other.texture() != null && other.texture().width() == other.texture().height()) {
				texture(other.texture(), x, y, size, size, 0, 0, 1, 1);
				return;
			}
			fill(x + scale, y + scale, x + size - scale, y + size - scale, 0xFF7A6A9A);
			String name = itemId.substring(itemId.indexOf(':') + 1);
			text(name.isEmpty() ? "?" : name.substring(0, 1), x + size / 2 - 2, y + size / 2 - 4, 0xFFFFFFFF, true, 1);
		}

		@Override
		public void slot(int x, int y) {
			fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
			fill(x, y, x + 17, y + 1, 0xFF373737);
			fill(x, y, x + 1, y + 17, 0xFF373737);
			fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
			fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
		}

		@Override
		public void button(int x, int y, int width, int height, boolean hovered, boolean active) {
			fill(x, y, x + width, y + height, 0xFF000000);
			fill(x + 1, y + 1, x + width - 1, y + height - 1, !active ? 0xFF2C2C2C : hovered ? 0xFF7E88BF : 0xFF6F6F6F);
			fill(x + 1, y + 1, x + width - 1, y + 2, active ? 0xFFA8A8A8 : 0xFF3C3C3C);
			fill(x + 1, y + height - 2, x + width - 1, y + height - 1, active ? 0xFF4A4A4A : 0xFF242424);
		}

		@Override
		public List<String> wrap(String text, int width) {
			List<String> lines = Font.wrap(text, width);
			return lines.isEmpty() ? List.of("") : lines;
		}
	}

	/** An approximate game font: per-character advances like vanilla's, drawn with the 3x5 preview glyphs. */
	static final class Font {
		private Font() {
		}

		static int advance(char character) {
			if ("i!.,:;|'".indexOf(character) >= 0) return 2;
			if ("l`".indexOf(character) >= 0) return 3;
			if (" It[]".indexOf(character) >= 0) return 4;
			if ("fk<>{}\"()*".indexOf(character) >= 0) return 5;
			if ("@~".indexOf(character) >= 0) return 7;
			return 6;
		}

		static int width(String text) {
			int width = 0;
			for (int index = 0; index < text.length(); index++) width += advance(text.charAt(index));
			return Math.max(0, width - 1);
		}

		/** Greedy word wrap at {@code width} text pixels, splitting over-long words. */
		static List<String> wrap(String text, int width) {
			List<String> lines = new ArrayList<>();
			StringBuilder line = new StringBuilder();
			for (String word : text.split(" ", -1)) {
				String candidate = line.isEmpty() ? word : line + " " + word;
				if (width(candidate) <= width) {
					line.setLength(0);
					line.append(candidate);
					continue;
				}
				if (!line.isEmpty()) lines.add(line.toString());
				line.setLength(0);
				String rest = word;
				while (width(rest) > width && rest.length() > 1) {
					int cut = rest.length() - 1;
					while (cut > 1 && width(rest.substring(0, cut)) > width) cut--;
					lines.add(rest.substring(0, cut));
					rest = rest.substring(cut);
				}
				line.append(rest);
			}
			lines.add(line.toString());
			return lines;
		}

		/** Draws {@code text} with its top-left at (x, y) image pixels, {@code pixel} image pixels per text pixel. */
		static void draw(PreviewImage image, String text, float x, float y, float pixel, int argb) {
			float cursor = x;
			for (int index = 0; index < text.length(); index++) {
				char character = text.charAt(index);
				int advance = advance(character);
				String glyph = PreviewImage.glyph(character);
				float cellWidth = Math.max(1, advance - 1) / 3.0F * pixel;
				float cellHeight = 7 / 5.0F * pixel;
				for (int row = 0; row < 5; row++) for (int column = 0; column < 3; column++) {
					if (glyph.charAt(row * 3 + column) != '1') continue;
					int x0 = Math.round(cursor + column * cellWidth);
					int y0 = Math.round(y + row * cellHeight);
					int x1 = Math.max(x0 + 1, Math.round(cursor + (column + 1) * cellWidth));
					int y1 = Math.max(y0 + 1, Math.round(y + (row + 1) * cellHeight));
					blendRect(image, x0, y0, x1 - x0, y1 - y0, argb);
				}
				cursor += advance * pixel;
			}
		}
	}

	/** Sample binding values: meters at 70%, numbers by the widgets that bind them, typical player and world values. */
	/** What a label value the preview cannot know draws as: 16 wide characters. */
	static final String UNKNOWN_TEXT = "WWWWWWWWWWWWWWWW";

	static final class Samples {
		private final GeneratedContentSpec content;
		private final Map<String, String> byWidget = new HashMap<>();
		private final Map<String, String> worstByWidget = new HashMap<>();

		Samples(GeneratedContentSpec content) {
			this.content = content;
			List<DynamicWidget> widgets = new ArrayList<>();
			if (content.screens() != null) for (DynamicScreen screen : content.screens().screens()) widgets.addAll(screen.widgets());
			if (content.workstation() != null && content.workstation().ui() != null) widgets.addAll(content.workstation().ui().widgets());
			for (DynamicWidget widget : widgets) {
				if (widget.binding() == null) continue;
				String sample = switch (widget.kind()) {
					case SLIDER, PROGRESS -> {
						double value = widget.min() + (widget.max() - widget.min()) * 0.6;
						if (widget.step() > 0) value = widget.min() + Math.round((value - widget.min()) / widget.step()) * widget.step();
						yield ScreenBinding.format(value, -1);
					}
					case TOGGLE -> "1";
					case TEXT_FIELD -> "sample";
					case LIST -> "First row\nSecond row\nThird row";
					case ITEM -> "minecraft:diamond";
					default -> null;
				};
				if (sample != null) byWidget.putIfAbsent(widget.binding(), sample);
				if (widget.kind() == DynamicWidget.Kind.SLIDER || widget.kind() == DynamicWidget.Kind.PROGRESS) {
					worstByWidget.putIfAbsent(widget.binding(), longer(ScreenBinding.format(widget.min(), -1),
							ScreenBinding.format(widget.max(), -1)));
				}
			}
		}

		/**
		 * The longest value a binding is likely to show, for label text: range ends for numbers, and
		 * {@link #UNKNOWN_TEXT} for text the preview cannot know (state, value, text).
		 */
		String worst(String binding) {
			String sample = worstByWidget.get(binding);
			if (sample != null) return sample;
			ScreenBinding parsed;
			try {
				parsed = ScreenBinding.parse(binding);
			} catch (IllegalArgumentException invalid) {
				return null;
			}
			return switch (parsed.source()) {
				case METER, METER_MAX, METER_MIN -> {
					DynamicMeter meter = meter(parsed.argument());
					yield meter == null ? value(binding)
							: longer(ScreenBinding.format(meter.min(), -1), ScreenBinding.format(meter.max(), -1));
				}
				case CHANNEL -> {
					DynamicWorkstationStateChannel channel = content.workstation() == null || content.workstation().ui() == null
							? null : content.workstation().ui().stateChannel(parsed.argument());
					yield channel == null ? value(binding)
							: longer(Integer.toString(channel.minimum()), Integer.toString(channel.maximum()));
				}
				case STATE, VALUE, TEXT -> UNKNOWN_TEXT;
				default -> value(binding);
			};
		}

		private static String longer(String a, String b) {
			return Font.width(b) > Font.width(a) ? b : a;
		}

		String value(String binding) {
			String sample = byWidget.get(binding);
			if (sample != null) return sample;
			ScreenBinding parsed;
			try {
				parsed = ScreenBinding.parse(binding);
			} catch (IllegalArgumentException invalid) {
				return null;
			}
			String argument = parsed.argument();
			return switch (parsed.source()) {
				case METER, METER_MAX, METER_MIN -> {
					DynamicMeter meter = meter(argument);
					if (meter == null) yield null;
					double value = parsed.source() == ScreenBinding.Source.METER_MAX ? meter.max()
							: parsed.source() == ScreenBinding.Source.METER_MIN ? meter.min()
							: meter.min() + (meter.max() - meter.min()) * 0.7;
					yield ScreenBinding.format(value, -1);
				}
				case CHANNEL -> {
					DynamicWorkstationStateChannel channel = content.workstation() == null || content.workstation().ui() == null
							? null : content.workstation().ui().stateChannel(argument);
					yield channel == null ? null : Integer.toString(channel.initialValue() != 0 ? channel.initialValue()
							: channel.minimum() + (int) Math.round((channel.maximum() - channel.minimum()) * 0.6));
				}
				case TIMER -> "12.5";
				case COOLDOWN -> "3";
				case PLAYER -> switch (argument) {
					case "health", "max_health" -> "20";
					case "food" -> "18";
					case "saturation" -> "5";
					case "air" -> "300";
					case "armor" -> "8";
					case "level" -> "7";
					case "xp" -> "0.4";
					case "x" -> "120";
					case "y" -> "64";
					case "z" -> "-40";
					default -> "1";
				};
				case WORLD -> switch (argument) {
					case "time" -> "6000";
					case "day" -> "3";
					default -> "0";
				};
				case HOST -> switch (argument) {
					case "x" -> "120";
					case "y" -> "64";
					case "z" -> "-40";
					case "redstone" -> "0";
					default -> "20";
				};
				case TEXT -> "text";
				default -> "42";
			};
		}

		private DynamicMeter meter(String reference) {
			if (reference.indexOf(':') < 0) {
				return content.abilities() == null ? null : content.abilities().findMeter(reference);
			}
			DynamicContentDefinition other = DynamicContentCatalog.find(DynamicAbilitySpec.owner(reference));
			DynamicAbilitySpec abilities = other == null ? content.abilities() : other.abilities();
			return abilities == null ? null : abilities.findMeter(DynamicAbilitySpec.local(reference));
		}
	}

	/** Painter state for a still picture: one tab shown, nothing hovered or focused, list row 0 selected. */
	private record SampleState(Samples samples, String tab, List<DynamicWidget> widgets, int backdrop, ScreenTheme theme)
			implements WidgetPainter.State {
		@Override
		public String value(String binding) {
			if (isWhen(binding)) return "1";
			return samples.value(binding);
		}

		private boolean isWhen(String binding) {
			for (DynamicWidget widget : widgets) {
				if (binding.equals(widget.when()) || binding.equals(widget.enabledWhen())) return true;
			}
			return false;
		}

		@Override
		public String expand(String template) {
			return ScreenBinding.expand(template, samples::value);
		}

		@Override
		public String labelText(DynamicWidget label) {
			return ScreenPreview.labelText(label, samples);
		}

		@Override
		public boolean tabActive(String tab) {
			return this.tab == null || this.tab.equals(tab);
		}

		@Override
		public int hovered() {
			return -1;
		}

		@Override
		public int focused() {
			return -1;
		}

		@Override
		public String editing(int index) {
			return null;
		}

		@Override
		public int scroll(int index) {
			return 0;
		}

		@Override
		public int selected(int index) {
			return 0;
		}

		@Override
		public double dragging(int index) {
			return Double.NaN;
		}

		@Override
		public long ticks() {
			return 0;
		}
	}
}
