package com.yeyito.littlechemistry.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import com.yeyito.littlechemistry.gameplay.uimixin.SlotPositionAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static com.yeyito.littlechemistry.client.ui.StationStyle.*;

/**
 * Little Chemistry's crafting table and crafting stations: one dark panel with the request box, the 3x3 grid, the
 * station's work (hand crank, power, automation) and result, the judge's verdict with what is missing, and the world's
 * goals beside it. Replaces vanilla's crafting screen for every {@link CraftingMenu} (tables, the portable table, and
 * stations that open one); the menu and its slots are vanilla's, only moved.
 */
public class StationCraftingScreen extends AbstractContainerScreen<CraftingMenu> {
	static final int W = 280;
	static final int H = 230;
	static final int GRID_X = 10;
	static final int GRID_Y = 44;
	static final int ARROW_X = 68;
	static final int ARROW_Y = 63;
	static final int RESULT_X = 98;
	static final int RESULT_Y = 54;
	static final int CARD_X = 132;
	static final int CARD_Y = 40;
	static final int CARD_H = 92;
	static final int INV_Y = H - 82;
	static final int GOALS_W = 136;

	private final CraftDock dock;
	private EditBox request;
	private boolean goalsOpen;
	private boolean cranking;
	private double crankAngle;

	public StationCraftingScreen(CraftingMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, W, H);
		dock = new CraftDock(this, menu, this::toggleGoals);
	}

	@Override
	protected void init() {
		super.init();
		if (goalsOpen) {
			int start = Math.max(2, (width - W - GOALS_W - 2) / 2);
			leftPos = start + GOALS_W + 2;
		}
		moveSlots();
		request = dock.request(leftPos + 13, topPos + 23, W - 26 - CraftDock.MAKE_W);
		addRenderableWidget(request);
	}

	/** Grid, result and inventory slots in this layout (positions only; the menu is vanilla's). */
	private void moveSlots() {
		for (Slot slot : menu.slots) {
			int index = slot.index;
			int x;
			int y;
			if (index == 0) {
				x = RESULT_X + 5;
				y = RESULT_Y + 5;
			} else if (index <= 9) {
				x = GRID_X + 1 + ((index - 1) % 3) * 18;
				y = GRID_Y + 1 + ((index - 1) / 3) * 18;
			} else if (index <= 36) {
				x = (W - 162) / 2 + 1 + ((index - 10) % 9) * 18;
				y = INV_Y + 1 + ((index - 10) / 9) * 18;
			} else if (index <= 45) {
				x = (W - 162) / 2 + 1 + (index - 37) * 18;
				y = INV_Y + 59;
			} else {
				continue;
			}
			((SlotPositionAccessor) slot).littleChemistry$setX(x);
			((SlotPositionAccessor) slot).littleChemistry$setY(y);
		}
	}

	// ---- drawing ------------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		dock.begin();
		int x = leftPos;
		int y = topPos;
		if (goalsOpen) {
			panel(g, x - GOALS_W - 2, y, GOALS_W, H);
			dock.drawGoals(g, x - GOALS_W - 2, y, GOALS_W, H, mouseX, mouseY, true);
		}
		panel(g, x, y, W, H);
		CraftPanel.Work work = CraftPanel.work(menu);
		drawHeader(g, x, y, work);
		dock.drawRequest(g, x + 8, y + 19, W - 16, mouseX, mouseY);
		for (int r = 0; r < 3; r++) {
			for (int c = 0; c < 3; c++) slot(g, x + GRID_X + c * 18, y + GRID_Y + r * 18, 18, SLOT_RING);
		}
		drawWork(g, x, y, work, mouseX, mouseY);
		ItemStack result = menu.getSlot(0).getItem();
		slot(g, x + RESULT_X, y + RESULT_Y, 26, result.isEmpty() ? SLOT_RING : ACCENT_DARK);
		dock.drawCard(g, x + CARD_X, y + CARD_Y, W - 8 - CARD_X, CARD_H, result);
		hline(g, x + 8, x + W - 8, y + CARD_Y + CARD_H + 3, RING);
		for (int r = 0; r < 4; r++) {
			int rowY = y + INV_Y + (r == 3 ? 58 : r * 18);
			for (int c = 0; c < 9; c++) slot(g, x + (W - 162) / 2 + c * 18, rowY, 18, SLOT_RING);
		}
		if (!goalsOpen) dock.drawGoalsTab(g, x, y + 24, mouseX, mouseY, false);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
		// the panel draws its own title
	}

	private void drawHeader(GuiGraphicsExtractor g, int x, int y, CraftPanel.Work work) {
		g.text(font, StationStyle.fit(font, title.getString(), 150), x + 8, y + 7, TEXT, true);
		if (work == null) return;
		String tier = "Tier " + work.tier();
		int tx = x + W - 8 - font.width(tier);
		g.text(font, tier, tx, y + 7, DIM, false);
		modeGlyph(g, tx - 12, y + 6, work.mode(), work.mode() == CraftPanel.WorkMode.MANUAL ? DIM : ACCENT);
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(title.getString() + ", tier " + work.tier()).withColor(TEXT));
		lines.add(Component.literal(work.depthCap() < 0 ? "Makes anything, however many steps from basics"
				: "Makes things up to " + work.depthCap() + (work.depthCap() == 1 ? " step" : " steps") + " from basics")
				.withColor(DIM));
		lines.add(Component.literal(switch (work.mode()) {
			case MANUAL -> "Worked by hand";
			case POWERED -> "Runs on charge";
			case AUTOMATED -> "Runs by itself, fed by hoppers";
		}).withColor(DIM));
		dock.hover(tx - 12, y + 5, x + W - 8 - (tx - 12), 11, lines, null);
	}

	private void drawWork(GuiGraphicsExtractor g, int x, int y, CraftPanel.Work work, int mouseX, int mouseY) {
		int ax = x + ARROW_X;
		int ay = y + ARROW_Y;
		double progress = work == null ? 0 : work.progress();
		arrow(g, ax, ay, 24, progress, work != null && work.state() == CraftPanel.WorkState.DONE ? OK : ACCENT);
		if (work == null) return;
		switch (work.mode()) {
			case MANUAL -> {
				int cx = ax + 12;
				int cy = ay + 26;
				boolean hovered = Math.hypot(mouseX - cx, mouseY - cy) <= 10;
				crank(g, cx, cy, crankAngle, cranking, hovered);
			}
			case POWERED, AUTOMATED -> {
				if (work.hasCharge()) {
					boolean none = work.state() == CraftPanel.WorkState.NO_POWER || work.charge() <= 0;
					bar(g, ax, ay + 14, 24, 3, work.charge(), none ? BAD : work.charge() < 0.15 ? WARN : ACCENT);
					if (none) {
						String label = "No power";
						g.text(font, label, ax + 12 - font.width(label) / 2, ay + 20, BAD, false);
					}
				}
			}
		}
		if (work.state() == CraftPanel.WorkState.OVER_CAP && work.requiredTier() > 0) {
			String label = "Needs tier " + work.requiredTier();
			g.text(font, label, ax + 12 - font.width(label) / 2, ay + 38, WARN, false);
		}
	}

	private void toggleGoals(boolean open) {
		goalsOpen = open;
		rebuildWidgets();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		if (hoveredSlot != null && hoveredSlot.hasItem()) return;
		dock.tooltip(g, mouseX, mouseY);
	}

	// ---- input --------------------------------------------------------------------------------------------------

	@Override
	protected void containerTick() {
		super.containerTick();
		if (cranking) crankAngle += 0.45;
		CraftPanel.Work work = CraftPanel.work(menu);
		if (cranking && (work == null || work.mode() != CraftPanel.WorkMode.MANUAL)) stopCrank();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (dock.click(mx, my, event.button())) return true;
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			CraftPanel.Work work = CraftPanel.work(menu);
			if (work != null && work.mode() == CraftPanel.WorkMode.MANUAL
					&& Math.hypot(mx - (leftPos + ARROW_X + 12), my - (topPos + ARROW_Y + 26)) <= 10) {
				cranking = true;
				CraftPanel.crank(menu, true);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (cranking && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			stopCrank();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (dock.scroll(x, y, scrollY)) return true;
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (dock.key(event)) return true;
		if (request != null && request.isFocused() && event.key() != InputConstants.KEY_ESCAPE) return true;
		return super.keyPressed(event);
	}

	private void stopCrank() {
		if (!cranking) return;
		cranking = false;
		CraftPanel.crank(menu, false);
	}

	@Override
	public void removed() {
		stopCrank();
		super.removed();
	}
}
