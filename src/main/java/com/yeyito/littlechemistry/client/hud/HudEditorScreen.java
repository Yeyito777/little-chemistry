package com.yeyito.littlechemistry.client.hud;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ability.AbilityIndex;
import com.yeyito.littlechemistry.ability.layout.HudLayoutStore;
import com.yeyito.littlechemistry.ability.layout.HudPlacement;
import com.yeyito.littlechemistry.ability.layout.HudRect;
import com.yeyito.littlechemistry.ability.layout.HudSnap;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Edit mode for the HUD over the live game: every Little Chemistry HUD element on screen right now (with its real
 * content) can be dragged, scaled by a corner or the scroll wheel, hidden and reset. Positions snap to screen edges,
 * centre lines and other elements (Shift drags freely), optionally to a grid. The layout is saved per server.
 */
public final class HudEditorScreen extends Screen {
	public static final Component TITLE = Component.translatable("screen.little_chemistry.hud_layout");
	private static final Component HIDE = Component.translatable("screen.little_chemistry.hud_layout.hide");
	private static final Component SHOW = Component.translatable("screen.little_chemistry.hud_layout.show");
	private static final Component RESET = Component.translatable("screen.little_chemistry.hud_layout.reset");
	private static final Component RESET_ALL = Component.translatable("screen.little_chemistry.hud_layout.reset_all");
	private static final Component GRID = Component.translatable("screen.little_chemistry.hud_layout.grid");
	private static final Component VEHICLE = Component.translatable("screen.little_chemistry.hud_layout.vehicle");
	private static final Component ABILITY_BAR = Component.translatable("screen.little_chemistry.ability_keys");
	private static final Identifier ABILITY_ICON = LittleChemistry.id("ability_keys");
	private static final int GRID_SIZE = 8;
	private static final int HANDLE = 3;
	private static final int SCREEN_PADDING = 4;
	private final Screen lastScreen;
	private final Map<String, ItemStack> icons = new HashMap<>();
	private List<HudLayouts.Drawn> drawn = List.of();
	private String selected;
	private Drag drag;
	private int guideX = HudSnap.NONE;
	private int guideY = HudSnap.NONE;
	private Button hide;
	private Button reset;
	private final List<AbstractWidget> toolbar = new ArrayList<>();
	/** The selected or hovered element's name row this frame (the toolbar keeps clear of it). */
	private HudRect nameRow;

	/** {@code corner} -1 moves; 0..3 (top-left, top-right, bottom-left, bottom-right) scales about the opposite one. */
	private record Drag(String key, int corner, double mouseX, double mouseY, HudRect start, int naturalWidth,
			int naturalHeight) {
	}

	public HudEditorScreen(Screen lastScreen) {
		super(TITLE);
		this.lastScreen = lastScreen;
	}

	public static void open() {
		Minecraft client = Minecraft.getInstance();
		client.gui.setScreen(new HudEditorScreen(client.gui.screen()));
	}

	@Override
	protected void init() {
		HudLayouts.setEditing(true);
		toolbar.clear();
		toolbar.add(addRenderableWidget(CycleButton.onOffBuilder(HudLayouts.store().grid()).create(0, 0, 80, 20, GRID,
				(button, value) -> {
					HudLayouts.store().setGrid(value);
					HudLayouts.save();
				})));
		toolbar.add(addRenderableWidget(Button.builder(RESET_ALL, button -> {
			HudLayouts.resetAll();
			selected = null;
		}).width(80).build()));
		toolbar.add(addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).width(80).build()));
		hide = addRenderableWidget(Button.builder(HIDE, button -> toggleHidden()).width(40).build());
		reset = addRenderableWidget(Button.builder(RESET, button -> {
			if (selected != null) HudLayouts.reset(selected);
		}).width(40).build());
		hide.setHeight(14);
		reset.setHeight(14);
		hide.visible = false;
		reset.visible = false;
		placeToolbar();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void removed() {
		HudLayouts.setEditing(false);
		HudLayouts.save();
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(lastScreen);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (!HudLayouts.store().grid()) return;
		for (int x = GRID_SIZE; x < width; x += GRID_SIZE) graphics.fill(x, 0, x + 1, height, 0x14FFFFFF);
		for (int y = GRID_SIZE; y < height; y += GRID_SIZE) graphics.fill(0, y, width, y + 1, 0x14FFFFFF);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		drawn = new ArrayList<>(HudLayouts.frameDone());
		HudLayouts.Drawn current = find(selected);
		if (current == null && drag == null) selected = null;
		HudLayouts.Drawn hovered = drag == null ? at(mouseX, mouseY) : null;
		for (HudLayouts.Drawn element : drawn) {
			HudRect box = element.box();
			if (element.hidden()) graphics.fill(box.x(), box.y(), box.right(), box.bottom(), 0xB0101010);
			int color = element.key().equals(selected) ? 0xFFFFD040 : element == hovered ? 0xC0FFFFFF
					: element.hidden() ? 0x80FF6060 : 0x60FFFFFF;
			graphics.outline(box.x() - 1, box.y() - 1, box.w() + 2, box.h() + 2, color);
		}
		if (current != null) {
			HudRect box = current.box();
			for (int corner = 0; corner < 4; corner++) {
				int cx = (corner & 1) == 0 ? box.x() - 1 : box.right();
				int cy = (corner & 2) == 0 ? box.y() - 1 : box.bottom();
				graphics.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFD040);
			}
		}
		if (drag != null && drag.corner() < 0) {
			if (guideX != HudSnap.NONE) graphics.fill(guideX, 0, guideX + 1, height, 0x90FFD040);
			if (guideY != HudSnap.NONE) graphics.fill(0, guideY, width, guideY + 1, 0x90FFD040);
		}
		HudLayouts.Drawn named = current != null ? current : hovered;
		hide.visible = false;
		reset.visible = false;
		nameRow = null;
		if (named != null) label(graphics, named, named == current);
		if (drag == null) placeToolbar();
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** Icon and name of the element's invention beside its box; with the element's buttons when selected. */
	private void label(GuiGraphicsExtractor graphics, HudLayouts.Drawn element, boolean buttons) {
		Component name = name(element);
		int textWidth = font.width(name);
		int rowWidth = 16 + 3 + textWidth + (buttons ? 4 + hide.getWidth() + 2 + reset.getWidth() : 0);
		HudRect box = element.box();
		int rowHeight = 16;
		int y = box.y() - rowHeight - 3;
		if (y < SCREEN_PADDING) y = box.bottom() + 3;
		if (y + rowHeight > height - SCREEN_PADDING) y = Math.max(SCREEN_PADDING, box.y());
		int x = Math.max(SCREEN_PADDING, Math.min(box.x(), width - SCREEN_PADDING - rowWidth));
		nameRow = new HudRect(x - 2, y - 1, rowWidth + 4, rowHeight + 2);
		graphics.fill(x - 2, y - 1, x + 16 + 3 + textWidth + 2, y + rowHeight + 1, 0xC0000000);
		if (element.owner() == null) {
			if (HudLayoutStore.ABILITY_BAR.equals(element.key())) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ABILITY_ICON, x + 1, y + 1, 13, 13);
			}
		} else {
			ItemStack icon = icon(element.owner());
			if (!icon.isEmpty()) graphics.item(icon, x, y);
		}
		graphics.text(font, name, x + 19, y + 4, 0xFFFFFFFF, true);
		if (buttons) {
			int bx = x + 16 + 3 + textWidth + 6;
			hide.setMessage(element.hidden() ? SHOW : HIDE);
			hide.setPosition(bx, y + 1);
			reset.setPosition(bx + hide.getWidth() + 2, y + 1);
			reset.active = HudLayouts.placement(element.key()) != null;
			hide.visible = true;
			reset.visible = true;
		}
	}

	private Component name(HudLayouts.Drawn element) {
		if (element.owner() == null) {
			return HudLayoutStore.VEHICLE.equals(element.key()) ? VEHICLE : ABILITY_BAR;
		}
		DynamicContentDefinition definition = AbilityIndex.current().owner(element.owner());
		if (definition == null) return Component.literal(element.owner());
		return icon(element.owner()).getHoverName().copy().withStyle(definition.rarityTier().color());
	}

	private ItemStack icon(String owner) {
		return icons.computeIfAbsent(owner, name -> {
			DynamicContentDefinition definition = AbilityIndex.current().owner(name);
			return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
		});
	}

	/** Grid, Reset All and Done: at the top centre, or the first other spot that covers no element. */
	private void placeToolbar() {
		int total = -4;
		for (AbstractWidget button : toolbar) total += button.getWidth() + 4;
		int[][] spots = {{(width - total) / 2, SCREEN_PADDING}, {(width - total) / 2, height / 2 - 48},
				{(width - total) / 2, height / 3}, {SCREEN_PADDING, height / 2 - 10}, {width - total - SCREEN_PADDING, height / 2 - 10}};
		int[] spot = spots[0];
		for (int[] candidate : spots) {
			HudRect row = new HudRect(candidate[0], candidate[1], total, 20);
			boolean free = nameRow == null || !row.overlaps(nameRow, 2);
			for (HudLayouts.Drawn element : drawn) {
				if (!free) break;
				if (row.overlaps(element.box(), 2)) free = false;
			}
			if (free) {
				spot = candidate;
				break;
			}
		}
		int x = spot[0];
		for (AbstractWidget button : toolbar) {
			button.setPosition(x, spot[1]);
			x += button.getWidth() + 4;
		}
	}

	private HudLayouts.Drawn find(String key) {
		if (key == null) return null;
		for (HudLayouts.Drawn element : drawn) {
			if (element.key().equals(key)) return element;
		}
		return null;
	}

	/** The topmost element under the point (drawn last). */
	private HudLayouts.Drawn at(double x, double y) {
		for (int i = drawn.size() - 1; i >= 0; i--) {
			if (drawn.get(i).box().contains(x, y)) return drawn.get(i);
		}
		return null;
	}

	private int corner(HudRect box, double x, double y) {
		for (int corner = 0; corner < 4; corner++) {
			int cx = (corner & 1) == 0 ? box.x() - 1 : box.right();
			int cy = (corner & 2) == 0 ? box.y() - 1 : box.bottom();
			if (Math.abs(x - cx) <= HANDLE && Math.abs(y - cy) <= HANDLE) return corner;
		}
		return -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) return true;
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		HudLayouts.Drawn current = find(selected);
		if (current != null) {
			int corner = corner(current.box(), event.x(), event.y());
			if (corner >= 0) {
				drag = new Drag(current.key(), corner, event.x(), event.y(), current.box(), current.naturalWidth(),
						current.naturalHeight());
				return true;
			}
		}
		HudLayouts.Drawn hit = at(event.x(), event.y());
		if (hit == null) {
			selected = null;
			return false;
		}
		selected = hit.key();
		drag = new Drag(hit.key(), -1, event.x(), event.y(), hit.box(), hit.naturalWidth(), hit.naturalHeight());
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (drag == null) return super.mouseDragged(event, dx, dy);
		HudRect start = drag.start();
		boolean hidden = hidden(drag.key());
		if (drag.corner() < 0) {
			HudRect moved = start.at((int) Math.round(start.x() + event.x() - drag.mouseX()),
					(int) Math.round(start.y() + event.y() - drag.mouseY()));
			int h = HudPlacement.horizontal(moved, width);
			int v = HudPlacement.vertical(moved, height);
			if (event.hasShiftDown()) {
				guideX = HudSnap.NONE;
				guideY = HudSnap.NONE;
			} else {
				List<String> keys = new ArrayList<>();
				List<HudRect> others = others(drag.key(), keys);
				HudSnap.Result snap = HudSnap.move(moved, width, height, others, HudSnap.THRESHOLD,
						HudLayouts.store().grid() ? GRID_SIZE : 0);
				moved = moved.at(snap.x(), snap.y());
				guideX = snap.guideX();
				guideY = snap.guideY();
				// Lined up with another element: anchor like it on that axis, so the two stay together on any screen.
				if (snap.otherX() >= 0) h = anchorOf(keys.get(snap.otherX()), others.get(snap.otherX()), true);
				if (snap.otherY() >= 0) v = anchorOf(keys.get(snap.otherY()), others.get(snap.otherY()), false);
			}
			HudLayouts.set(drag.key(), HudPlacement.of(moved, width, height, scaleOf(drag.key()), hidden, h, v));
			return true;
		}
		boolean right = (drag.corner() & 1) != 0;
		boolean bottom = (drag.corner() & 2) != 0;
		int fixedX = right ? start.x() : start.right();
		int fixedY = bottom ? start.y() : start.bottom();
		double w = right ? event.x() - fixedX : fixedX - event.x();
		double h = bottom ? event.y() - fixedY : fixedY - event.y();
		float scale = HudSnap.scale((float) Math.max(w / drag.naturalWidth(), h / drag.naturalHeight()));
		int sw = HudPlacement.scaled(drag.naturalWidth(), scale);
		int sh = HudPlacement.scaled(drag.naturalHeight(), scale);
		HudRect box = new HudRect(right ? fixedX : fixedX - sw, bottom ? fixedY : fixedY - sh, sw, sh);
		HudLayouts.set(drag.key(), HudPlacement.of(box, width, height, scale, hidden));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (drag != null) {
			drag = null;
			guideX = HudSnap.NONE;
			guideY = HudSnap.NONE;
			HudLayouts.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (drag != null || scrollY == 0) return false;
		HudLayouts.Drawn hit = at(x, y);
		if (hit == null) hit = find(selected);
		if (hit == null) return false;
		selected = hit.key();
		float scale = HudSnap.scale(scaleOf(hit.key()) + (scrollY > 0 ? 0.1F : -0.1F));
		HudRect box = hit.box();
		int sw = HudPlacement.scaled(hit.naturalWidth(), scale);
		int sh = HudPlacement.scaled(hit.naturalHeight(), scale);
		HudRect scaled = new HudRect(box.centerX() - sw / 2, box.centerY() - sh / 2, sw, sh);
		HudLayouts.set(hit.key(), HudPlacement.of(scaled, width, height, scale, hit.hidden()));
		HudLayouts.save();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		HudLayouts.Drawn current = find(selected);
		if (current != null && drag == null) {
			int step = event.hasShiftDown() ? GRID_SIZE : 1;
			int dx = event.isLeft() ? -step : event.isRight() ? step : 0;
			int dy = event.isUp() ? -step : event.isDown() ? step : 0;
			if (dx != 0 || dy != 0) {
				HudRect box = current.box();
				HudRect moved = box.at(Math.max(0, Math.min(width - box.w(), box.x() + dx)),
						Math.max(0, Math.min(height - box.h(), box.y() + dy)));
				HudLayouts.set(current.key(), HudPlacement.of(moved, width, height, scaleOf(current.key()), current.hidden()));
				HudLayouts.save();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private void toggleHidden() {
		if (selected == null) return;
		HudPlacement placement = HudLayouts.placement(selected);
		boolean hidden = placement == null || !placement.hidden();
		HudLayouts.set(selected, placement == null ? HudPlacement.HIDDEN : placement.withHidden(hidden));
		HudLayouts.save();
	}

	private boolean hidden(String key) {
		HudPlacement placement = HudLayouts.placement(key);
		return placement != null && placement.hidden();
	}

	private float scaleOf(String key) {
		HudPlacement placement = HudLayouts.placement(key);
		return placement == null || !placement.moved() ? 1.0F : placement.scale();
	}

	/** Other shown elements and the vanilla hotbar (key null): what a dragged element snaps to. */
	private List<HudRect> others(String key, List<String> keys) {
		List<HudRect> boxes = new ArrayList<>(drawn.size() + 1);
		boxes.add(new HudRect(width / 2 - 91, height - 22, 182, 22));
		keys.add(null);
		for (HudLayouts.Drawn element : drawn) {
			if (!element.key().equals(key) && !element.hidden()) {
				boxes.add(element.box());
				keys.add(element.key());
			}
		}
		return boxes;
	}

	/** An element's anchor on one axis: its saved one, else the nearest third (the hotbar: centre, bottom). */
	private int anchorOf(String key, HudRect box, boolean horizontal) {
		if (key == null) return horizontal ? 0 : 1;
		HudPlacement placement = HudLayouts.placement(key);
		if (placement != null && placement.moved()) return horizontal ? placement.h() : placement.v();
		return horizontal ? HudPlacement.horizontal(box, width) : HudPlacement.vertical(box, height);
	}
}
