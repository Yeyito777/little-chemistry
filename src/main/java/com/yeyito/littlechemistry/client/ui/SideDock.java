package com.yeyito.littlechemistry.client.ui;

import com.yeyito.littlechemistry.client.DynamicWorkstationScreen;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import com.yeyito.littlechemistry.gameplay.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.ItemStack;

import static com.yeyito.littlechemistry.client.ui.StationStyle.*;

/**
 * The craft dock beside screens that are not LC's own station screen: AI-generated workstations and the inventory's
 * 2x2 grid. A dark column left of the container with the request box (and Make), then the judge's verdict with what
 * is missing, or the goals list (its tab switches; a new verdict switches back). Hidden when there is no room, e.g.
 * while the vanilla recipe book is open.
 */
public final class SideDock {
	static final int W = 132;
	static final int GAP = 4;
	static final int MIN_H = 166;

	private final AbstractContainerScreen<?> screen;
	private final AbstractContainerScreenAccessor bounds;
	private final CraftDock dock;
	private final EditBox request;
	private boolean goals;
	private String shownVerdict;

	private SideDock(AbstractContainerScreen<?> screen) {
		this.screen = screen;
		this.bounds = (AbstractContainerScreenAccessor) screen;
		this.dock = new CraftDock(screen, screen.getMenu(), open -> goals = open);
		this.request = dock.request(0, 0, W - 18 - CraftDock.MAKE_W);
		this.shownVerdict = dock.verdictKey();
		goals = !dock.hasVerdict();
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof DynamicWorkstationScreen || screen instanceof InventoryScreen)) return;
			AbstractContainerScreen<?> container = (AbstractContainerScreen<?>) screen;
			if (!(container.getMenu() instanceof AiRecipeMenuAccess)) return;
			SideDock side = new SideDock(container);
			Screens.getWidgets(screen).add(side.request);
			ScreenEvents.beforeExtract(screen).register((shown, g, mouseX, mouseY, delta) -> side.place());
			ScreenEvents.afterBackground(screen).register((shown, g, mouseX, mouseY, delta) -> side.draw(g, mouseX, mouseY));
			ScreenEvents.afterExtract(screen).register((shown, g, mouseX, mouseY, delta) -> {
				if (side.shown()) side.dock.tooltip(g, mouseX, mouseY);
			});
			ScreenMouseEvents.allowMouseClick(screen).register((shown, event) -> {
				if (!side.shown()) return true;
				boolean onBox = side.request.isMouseOver(event.x(), event.y());
				if (!onBox && side.request.isFocused()) {
					side.request.setFocused(false);
					screen.setFocused(null);
				}
				return !side.dock.click(event.x(), event.y(), event.button());
			});
			ScreenMouseEvents.allowMouseScroll(screen).register((shown, mouseX, mouseY, horizontal, vertical) ->
					!(side.shown() && side.dock.scroll(mouseX, mouseY, vertical)));
			ScreenKeyboardEvents.allowKeyPress(screen).register((shown, event) -> {
				if (!side.shown() || !side.request.isFocused()) return true;
				if (side.dock.key(event)) return false;
				// Escape closes the screen; nothing typed into the box reaches the screen's own keys.
				return event.isEscape();
			});
		});
	}

	private int x() {
		return bounds.littleChemistry$leftPos() - GAP - W;
	}

	private int y() {
		return bounds.littleChemistry$topPos();
	}

	private int height() {
		return Math.max(MIN_H, bounds.littleChemistry$imageHeight());
	}

	/** Room to the left, and the container centred (a recipe book pushes it right and takes the left side). */
	boolean shown() {
		int centred = (screen.width - bounds.littleChemistry$imageWidth()) / 2;
		return x() >= 14 && Math.abs(bounds.littleChemistry$leftPos() - centred) <= 1
				&& y() + height() <= screen.height;
	}

	private void place() {
		request.visible = shown();
		request.setPosition(x() + 13, y() + 10);
		String key = dock.verdictKey();
		if (!key.equals(shownVerdict)) {
			shownVerdict = key;
			if (dock.hasVerdict()) goals = false;
		}
	}

	private void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		dock.begin();
		if (!shown()) return;
		int x = x();
		int y = y();
		int h = height();
		panel(g, x, y, W, h);
		dock.drawRequest(g, x + 8, y + 6, W - 16, mouseX, mouseY);
		int top = y + 26;
		if (goals || !dock.hasVerdict()) {
			dock.drawGoals(g, x, top - 4, W, h - (top - 4 - y), mouseX, mouseY, false);
		} else {
			dock.drawCard(g, x + 6, top, W - 12, h - (top - y) - 6, ItemStack.EMPTY);
		}
		dock.drawGoalsTab(g, x, y + 24, mouseX, mouseY, goals || !dock.hasVerdict());
	}
}
