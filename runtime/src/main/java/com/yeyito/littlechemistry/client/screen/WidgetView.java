package com.yeyito.littlechemistry.client.screen;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.screen.DynamicWidget;
import com.yeyito.littlechemistry.screen.ScreenActionPayload;
import com.yeyito.littlechemistry.screen.ScreenBinding;
import com.yeyito.littlechemistry.screen.WidgetMenu;
import com.yeyito.littlechemistry.screen.WidgetPainter;
import com.yeyito.littlechemistry.screen.WidgetSync;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The interactive layer of a generated screen on the client, shared by generated screens and workstation screens:
 * draws through {@link WidgetPainter}, tracks hover, focus, drags, scroll, and tabs, and sends actions to the server.
 */
public final class WidgetView implements WidgetPainter.State {
	private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");
	private static final Identifier BUTTON = Identifier.withDefaultNamespace("widget/button");
	private static final Identifier BUTTON_HOVER = Identifier.withDefaultNamespace("widget/button_highlighted");
	private static final Identifier BUTTON_DISABLED = Identifier.withDefaultNamespace("widget/button_disabled");

	private final WidgetMenu menu;
	private final int containerId;
	private final List<DynamicWidget> widgets;
	private final Map<String, String> activeTabs = new HashMap<>();
	private final Map<Integer, Integer> scrolls = new HashMap<>();
	private final Map<Integer, Integer> selected = new HashMap<>();
	private final Map<String, ItemStack> items = new HashMap<>();
	private final Consumer<String> tabChanged;
	private int hovered = -1;
	private int focused = -1;
	private String editing;
	private int dragging = -1;
	private double dragFraction = Double.NaN;
	private long ticks;
	private Canvas canvas;
	private int held = -1;
	private float partialTick;
	private final Map<Integer, double[]> eased = new HashMap<>();

	public WidgetView(WidgetMenu menu, int containerId, Consumer<String> tabChanged) {
		this.menu = menu;
		this.containerId = containerId;
		this.widgets = menu.widgets();
		this.tabChanged = tabChanged;
		for (DynamicWidget widget : widgets) {
			if (widget.kind() == DynamicWidget.Kind.TABS) {
				String first = widget.options().getFirst();
				activeTabs.put(widget.id(), first.substring(0, first.indexOf(':')));
			}
		}
		notifyTabs();
	}

	@Override
	public int backdrop() {
		return menu.backdrop();
	}

	@Override
	public com.yeyito.littlechemistry.screen.ScreenTheme theme() {
		DynamicContentDefinition owner = menu.widgetOwner();
		return owner == null || owner.screens() == null ? com.yeyito.littlechemistry.screen.ScreenTheme.VANILLA
				: owner.screens().look();
	}

	@Override
	public boolean pressed(int index) {
		return index == held;
	}

	@Override
	public float partialTick() {
		return partialTick;
	}

	/** Gauges glide to new values over about a quarter second instead of jumping with each sync. */
	@Override
	public double shown(int index, double target) {
		long now = System.nanoTime();
		double[] state = eased.get(index);
		if (state == null) {
			eased.put(index, new double[] {target, now});
			return target;
		}
		double seconds = Math.min(0.25, (now - state[1]) / 1e9);
		state[1] = now;
		double next = state[0] + (target - state[0]) * Math.min(1, seconds * 12);
		if (Math.abs(target - next) < 0.002) next = target;
		state[0] = next;
		return next;
	}

	public boolean isEmpty() {
		return widgets.isEmpty();
	}

	public void tick() {
		ticks++;
	}

	private Map<String, DynamicTextureSpec> textures() {
		DynamicContentDefinition owner = menu.widgetOwner();
		return owner == null || owner.screens() == null ? Map.of() : owner.screens().textures();
	}

	/** Draws the widgets with the screen's top-left at (left, top). */
	public void render(GuiGraphicsExtractor graphics, Font font, int left, int top, int mouseX, int mouseY) {
		partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		canvas = new Canvas(graphics, font);
		hovered = widgetAt(mouseX - left, mouseY - top);
		graphics.pose().pushMatrix();
		graphics.pose().translate(left, top);
		WidgetPainter.paint(canvas, widgets, textures(), this);
		graphics.pose().popMatrix();
		if (hovered >= 0 && widgets.get(hovered).tooltip() != null) {
			graphics.setTooltipForNextFrame(font, font.split(Component.literal(expand(widgets.get(hovered).tooltip())), 170),
					mouseX, mouseY);
		}
	}

	/** Draws only a frame (background, slot frames) through the same canvas. */
	public void renderFrame(GuiGraphicsExtractor graphics, Font font, int left, int top,
			com.yeyito.littlechemistry.screen.DynamicScreen screen) {
		Canvas frameCanvas = new Canvas(graphics, font);
		graphics.pose().pushMatrix();
		graphics.pose().translate(left, top);
		WidgetPainter.frame(frameCanvas, screen, textures(), theme());
		graphics.pose().popMatrix();
	}

	private int widgetAt(int x, int y) {
		if (canvas == null) return -1;
		for (int index = widgets.size() - 1; index >= 0; index--) {
			DynamicWidget widget = widgets.get(index);
			if (!widget.kind().interactive() && widget.tooltip() == null) continue;
			if (!WidgetPainter.visible(widget, this)) continue;
			int[] box = WidgetPainter.bounds(canvas, widget, this);
			if (x >= box[0] && y >= box[1] && x < box[0] + box[2] && y < box[1] + box[3]) return index;
		}
		return -1;
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button, int left, int top) {
		int x = (int) Math.floor(mouseX) - left;
		int y = (int) Math.floor(mouseY) - top;
		int index = widgetAt(x, y);
		if (index < 0 || !widgets.get(index).kind().interactive()) {
			if (focused >= 0) commitField();
			return false;
		}
		DynamicWidget widget = widgets.get(index);
		if (focused >= 0 && focused != index) commitField();
		if (!WidgetPainter.enabled(widget, this)) return true;
		switch (widget.kind()) {
			case BUTTON -> {
				click();
				if (widget.hold()) {
					held = index;
					if (widget.binding() != null) menu.widgetSync().predict(widget.binding(), "1");
					send(index, 1, "");
				} else {
					send(index, 0, "");
				}
			}
			case TOGGLE -> {
				click();
				menu.widgetSync().predict(widget.binding(), ScreenBinding.truthy(value(widget.binding())) ? "0" : "1");
				send(index, 0, "");
			}
			case SLIDER -> {
				dragging = index;
				dragFraction = fraction(widget, x);
			}
			case TEXT_FIELD -> {
				focused = index;
				editing = value(widget.binding());
				textInput(true);
			}
			case LIST -> {
				int row = (y - widget.y() - 1) / WidgetPainter.ROW + scroll(index);
				List<String> rows = WidgetPainter.rows(value(widget.binding()));
				if (row >= 0 && row < rows.size() && x < widget.x() + widget.effectiveWidth() - 5) {
					selected.put(index, row);
					click();
					send(index, row, rows.get(row));
				}
			}
			case TABS -> {
				int[][] rects = WidgetPainter.tabRects(canvas, widget);
				for (int tab = 0; tab < rects.length; tab++) {
					int[] r = rects[tab];
					if (x >= r[0] && x < r[0] + r[2]) {
						String option = widget.options().get(tab);
						activeTabs.put(widget.id(), option.substring(0, option.indexOf(':')));
						click();
						notifyTabs();
					}
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	public boolean mouseDragged(double mouseX, int left) {
		if (dragging < 0) return false;
		dragFraction = fraction(widgets.get(dragging), (int) Math.floor(mouseX) - left);
		return true;
	}

	public boolean mouseReleased() {
		if (held >= 0) {
			release();
			return true;
		}
		if (dragging < 0) return false;
		DynamicWidget widget = widgets.get(dragging);
		double value = widget.min() + dragFraction * (widget.max() - widget.min());
		if (widget.step() > 0) value = widget.min() + Math.round((value - widget.min()) / widget.step()) * widget.step();
		value = Math.max(widget.min(), Math.min(widget.max(), value));
		menu.widgetSync().predict(widget.binding(), ScreenBinding.raw(value));
		send(dragging, value, "");
		dragging = -1;
		dragFraction = Double.NaN;
		return true;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount, int left, int top) {
		int x = (int) Math.floor(mouseX) - left;
		int y = (int) Math.floor(mouseY) - top;
		for (int index = widgets.size() - 1; index >= 0; index--) {
			DynamicWidget widget = widgets.get(index);
			if (widget.kind() != DynamicWidget.Kind.LIST || !WidgetPainter.visible(widget, this)) continue;
			if (x < widget.x() || y < widget.y() || x >= widget.x() + widget.effectiveWidth()
					|| y >= widget.y() + widget.effectiveHeight()) continue;
			int rows = WidgetPainter.rows(value(widget.binding())).size();
			int visible = Math.max(1, (widget.effectiveHeight() - 2) / WidgetPainter.ROW);
			int next = scroll(index) - (int) Math.signum(amount);
			scrolls.put(index, Math.max(0, Math.min(next, Math.max(0, rows - visible))));
			return true;
		}
		return false;
	}

	/** True while a text field holds the keyboard. */
	public boolean typing() {
		return focused >= 0;
	}

	public boolean keyPressed(int key, boolean paste) {
		if (focused < 0) return false;
		switch (key) {
			case InputConstants.KEY_BACKSPACE -> {
				if (!editing.isEmpty()) editing = editing.substring(0, editing.length() - 1);
			}
			case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> commitField();
			case InputConstants.KEY_ESCAPE -> {
				focused = -1;
				editing = null;
				textInput(false);
			}
			default -> {
				if (paste) {
					String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
					if (clip != null) charsTyped(clip.replaceAll("\\p{Cntrl}", ""));
				}
			}
		}
		return true;
	}

	public boolean charTyped(String text) {
		if (focused < 0) return false;
		charsTyped(text);
		return true;
	}

	private void charsTyped(String text) {
		int max = (int) widgets.get(focused).max();
		for (int i = 0; i < text.length() && editing.length() < max; i++) {
			char character = text.charAt(i);
			if (character >= ' ' && character != 127 && character != '§') editing += character;
		}
	}

	private void commitField() {
		if (focused < 0) return;
		DynamicWidget widget = widgets.get(focused);
		String text = editing == null ? "" : editing;
		menu.widgetSync().predict(widget.binding(), text);
		send(focused, 0, text);
		focused = -1;
		editing = null;
		textInput(false);
	}

	/** SDL delivers typed characters only while the screen reports a focused text input. */
	private static void textInput(boolean focused) {
		Minecraft minecraft = Minecraft.getInstance();
		net.minecraft.client.gui.screens.Screen screen = minecraft.gui.screen();
		if (screen != null) minecraft.onTextInputFocusChange(screen, focused);
	}

	/** Lets go of a held button: the binding returns to 0 and the behavior hears "release". */
	private void release() {
		DynamicWidget widget = widgets.get(held);
		if (widget.binding() != null) menu.widgetSync().predict(widget.binding(), "0");
		send(held, 0, "");
		held = -1;
	}

	/** Called when the screen closes: an unfinished text edit still counts, and a held button is let go. */
	public void close() {
		if (focused >= 0) commitField();
		if (held >= 0) release();
	}

	private double fraction(DynamicWidget widget, int x) {
		return Math.max(0, Math.min(1, (x - widget.x() - 4) / (double) Math.max(1, widget.effectiveWidth() - 8)));
	}

	private void send(int index, double number, String text) {
		ClientPlayNetworking.send(new ScreenActionPayload(containerId, index, number, text));
	}

	private static void click() {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	private void notifyTabs() {
		if (tabChanged == null) return;
		for (String tab : activeTabs.values()) tabChanged.accept(tab);
		if (activeTabs.isEmpty()) tabChanged.accept(null);
	}

	/** The currently selected tab ids (for slot visibility). */
	public java.util.Collection<String> activeTabs() {
		return activeTabs.values();
	}

	// ---- WidgetPainter.State ----------------------------------------------------------------------------------

	@Override
	public String value(String binding) {
		WidgetSync sync = menu.widgetSync();
		return sync.value(binding);
	}

	@Override
	public boolean tabActive(String tab) {
		return activeTabs.containsValue(tab);
	}

	@Override
	public int hovered() {
		return hovered;
	}

	@Override
	public int focused() {
		return focused;
	}

	@Override
	public String editing(int index) {
		return index == focused ? editing : null;
	}

	@Override
	public int scroll(int index) {
		return scrolls.getOrDefault(index, 0);
	}

	@Override
	public int selected(int index) {
		return selected.getOrDefault(index, -1);
	}

	@Override
	public double dragging(int index) {
		return index == dragging ? dragFraction : Double.NaN;
	}

	@Override
	public long ticks() {
		return ticks;
	}

	/** GUI drawing for {@link WidgetPainter}. */
	final class Canvas implements WidgetPainter.Canvas {
		private final GuiGraphicsExtractor graphics;
		private final Font font;

		Canvas(GuiGraphicsExtractor graphics, Font font) {
			this.graphics = graphics;
			this.font = font;
		}

		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
			if (x1 > x0 && y1 > y0 && (argb >>> 24) != 0) graphics.fill(x0, y0, x1, y1, argb);
		}

		@Override
		public void text(String text, int x, int y, int argb, boolean shadow, int scale) {
			if (scale == 1) {
				graphics.text(font, text, x, y, argb, shadow);
				return;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(scale, scale);
			graphics.text(font, text, 0, 0, argb, shadow);
			graphics.pose().popMatrix();
		}

		@Override
		public int textWidth(String text) {
			return font.width(text);
		}

		@Override
		public void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0,
				float u1, float v1) {
			if (width <= 0 || height <= 0) return;
			Identifier id = ScreenTextures.get(texture);
			if (id != null) graphics.blit(id, x, y, x + width, y + height, u0, u1, v0, v1);
		}

		@Override
		public void item(String itemId, int x, int y, int scale) {
			ItemStack stack = items.computeIfAbsent(itemId, WidgetView::stack);
			if (stack.isEmpty()) return;
			if (scale == 1) {
				graphics.item(stack, x, y);
				return;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(scale, scale);
			graphics.item(stack, 0, 0);
			graphics.pose().popMatrix();
		}

		@Override
		public void slot(int x, int y) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT, x, y, 18, 18);
		}

		@Override
		public void button(int x, int y, int width, int height, boolean hover, boolean active) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, !active ? BUTTON_DISABLED : hover ? BUTTON_HOVER : BUTTON,
					x, y, width, height);
		}

		@Override
		public List<String> wrap(String text, int width) {
			List<String> lines = new ArrayList<>();
			for (FormattedText line : font.getSplitter().splitLines(text, width, Style.EMPTY)) lines.add(line.getString());
			if (lines.isEmpty()) lines.add("");
			return lines;
		}
	}

	/** An item for an id: a vanilla or modded item id, or a generated content name. */
	static ItemStack stack(String id) {
		String trimmed = id.strip();
		DynamicContentDefinition generated = trimmed.startsWith("little_chemistry:")
				? DynamicContentCatalog.find(trimmed.substring("little_chemistry:".length()))
				: trimmed.indexOf(':') < 0 ? DynamicContentCatalog.find(trimmed) : null;
		if (generated != null) return DynamicContentObjects.createStack(generated);
		Identifier parsed = Identifier.tryParse(trimmed);
		if (parsed == null) return ItemStack.EMPTY;
		return BuiltInRegistries.ITEM.getOptional(parsed).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}
}
