package com.yeyito.littlechemistry.client.viewer;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** The paged ingredient grid with its search box, shown to the right of inventory and recipe screens. */
public final class IngredientListOverlay {
	public static final IngredientListOverlay INSTANCE = new IngredientListOverlay();
	private static final Identifier PAGE_BACKWARD = Identifier.withDefaultNamespace("recipe_book/page_backward");
	private static final Identifier PAGE_BACKWARD_HIGHLIGHTED =
			Identifier.withDefaultNamespace("recipe_book/page_backward_highlighted");
	private static final Identifier PAGE_FORWARD = Identifier.withDefaultNamespace("recipe_book/page_forward");
	private static final Identifier PAGE_FORWARD_HIGHLIGHTED =
			Identifier.withDefaultNamespace("recipe_book/page_forward_highlighted");
	private static final int CELL = 18;
	private static final int MARGIN = 4;
	private static final int NAV_HEIGHT = 20;
	private static final int SEARCH_HEIGHT = 18;

	private static final int CHEAT_BUTTON = 18;
	private static final ItemStack CHEAT_ICON = new ItemStack(net.minecraft.world.item.Items.COMMAND_BLOCK);
	private boolean hidden;
	private boolean cheatMode;
	private boolean layoutCheatButton;
	private int lastScreenWidth;
	private int lastScreenHeight;
	private int lastGuiRight;
	private String query = "";
	private boolean searchFocused;
	private int page;
	private EditBox search;
	private boolean active;
	private int left;
	private int right;
	private int gridX;
	private int gridY;
	private int columns;
	private int rows;
	private int navY;
	private int searchY;

	private IngredientListOverlay() {
	}

	public boolean hidden() {
		return hidden;
	}

	public void toggleHidden() {
		hidden = !hidden;
		if (hidden) setSearchFocused(false);
	}

	public boolean active() {
		return active && !hidden;
	}

	public String query() {
		return query;
	}

	/** Places the overlay in the free space to the right of the host GUI rectangle. */
	public void layout(int screenWidth, int screenHeight, int guiRight) {
		Font font = Minecraft.getInstance().font;
		lastScreenWidth = screenWidth;
		lastScreenHeight = screenHeight;
		lastGuiRight = guiRight;
		layoutCheatButton = RecipeViewerClient.cheatAllowed();
		left = guiRight + MARGIN;
		right = screenWidth - MARGIN;
		columns = (right - left) / CELL;
		navY = MARGIN;
		gridY = navY + NAV_HEIGHT;
		searchY = screenHeight - MARGIN - SEARCH_HEIGHT;
		rows = (searchY - MARGIN - gridY) / CELL;
		active = columns >= 3 && rows >= 2;
		if (!active) {
			setSearchFocused(false);
			return;
		}
		gridX = left + (right - left - columns * CELL) / 2;
		int searchLeft = gridX + (layoutCheatButton ? CHEAT_BUTTON + 2 : 0);
		int searchWidth = columns * CELL - (layoutCheatButton ? CHEAT_BUTTON + 2 : 0);
		boolean focused = searchFocused;
		if (search != null && search.isFocused()) search.setFocused(false);
		search = new EditBox(font, searchLeft + 1, searchY + 1, searchWidth - 2, SEARCH_HEIGHT - 2, Component.empty());
		search.setMaxLength(128);
		search.setValue(query);
		search.setResponder(value -> {
			if (!value.equals(query)) {
				query = value;
				page = 0;
			}
		});
		searchFocused = false;
		if (focused) setSearchFocused(true);
	}

	private List<IngredientList.Entry> visibleEntries() {
		return IngredientList.filtered(query);
	}

	private int perPage() {
		return Math.max(1, columns * rows);
	}

	private int pageCount() {
		return Math.max(1, (visibleEntries().size() + perPage() - 1) / perPage());
	}

	/** Cheat mode is on only while the player may still cheat. */
	public boolean cheating() {
		return cheatMode && RecipeViewerClient.cheatAllowed();
	}

	public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, boolean tooltips) {
		if (RecipeViewerClient.cheatAllowed() != layoutCheatButton && lastScreenWidth > 0) {
			layout(lastScreenWidth, lastScreenHeight, lastGuiRight);
		}
		if (!active()) return;
		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		List<IngredientList.Entry> entries = visibleEntries();
		int pages = pageCount();
		page = Math.floorMod(page, pages);

		int navLeft = gridX;
		int navRight = gridX + columns * CELL;
		boolean backHover = inside(mouseX, mouseY, navLeft, navY, 12, 17);
		boolean forwardHover = inside(mouseX, mouseY, navRight - 12, navY, 12, 17);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, backHover ? PAGE_BACKWARD_HIGHLIGHTED : PAGE_BACKWARD,
				navLeft, navY, 12, 17);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, forwardHover ? PAGE_FORWARD_HIGHLIGHTED : PAGE_FORWARD,
				navRight - 12, navY, 12, 17);
		String pageText = (page + 1) + "/" + pages;
		graphics.text(font, pageText, (navLeft + navRight - font.width(pageText)) / 2, navY + 5, 0xFFFFFFFF, true);

		if (cheating()) {
			graphics.fill(gridX, gridY, gridX + columns * CELL, gridY + rows * CELL, 0x30FF2020);
		}
		if (layoutCheatButton) {
			int buttonX = gridX;
			boolean buttonHover = inside(mouseX, mouseY, buttonX, searchY, CHEAT_BUTTON, SEARCH_HEIGHT);
			ViewerRendering.panel(graphics, buttonX, searchY, CHEAT_BUTTON, SEARCH_HEIGHT);
			if (cheating()) graphics.fill(buttonX + 2, searchY + 2, buttonX + CHEAT_BUTTON - 2, searchY + SEARCH_HEIGHT - 2, 0xFFB03030);
			else if (buttonHover) graphics.fill(buttonX + 2, searchY + 2, buttonX + CHEAT_BUTTON - 2, searchY + SEARCH_HEIGHT - 2, 0xFFA8A8A8);
			graphics.item(CHEAT_ICON, buttonX + 1, searchY + 1);
		}
		int start = page * perPage();
		ItemStack hovered = ItemStack.EMPTY;
		for (int index = 0; index < perPage() && start + index < entries.size(); index++) {
			int x = gridX + (index % columns) * CELL + 1;
			int y = gridY + (index / columns) * CELL + 1;
			ItemStack stack = entries.get(start + index).stack();
			if (inside(mouseX, mouseY, x - 1, y - 1, CELL, CELL)) {
				graphics.fill(x, y, x + 16, y + 16, 0x80FFFFFF);
				hovered = stack;
			}
			com.yeyito.littlechemistry.client.ui.LootTint.slot(graphics, x, y, stack);
			graphics.item(stack, x, y);
		}

		if (search != null) {
			if (!query.isEmpty() && entries.isEmpty()) search.setTextColor(0xFFFF5555);
			else search.setTextColor(0xFFE0E0E0);
			search.extractRenderState(graphics, mouseX, mouseY, partialTick);
		}
		if (tooltips && !hovered.isEmpty()) ViewerRendering.stackTooltip(graphics, hovered, List.of(), mouseX, mouseY);
	}

	public ItemStack stackAt(double mouseX, double mouseY) {
		if (!active()) return ItemStack.EMPTY;
		if (mouseX < gridX || mouseY < gridY || mouseX >= gridX + columns * CELL || mouseY >= gridY + rows * CELL) {
			return ItemStack.EMPTY;
		}
		int column = (int) ((mouseX - gridX) / CELL);
		int row = (int) ((mouseY - gridY) / CELL);
		int index = page * perPage() + row * columns + column;
		List<IngredientList.Entry> entries = visibleEntries();
		return index >= 0 && index < entries.size() ? entries.get(index).stack() : ItemStack.EMPTY;
	}

	/** True when the point lies in the overlay, so clicks there never reach the screen underneath. */
	public boolean contains(double mouseX, double mouseY) {
		return active() && mouseX >= left && mouseX < right && mouseY >= navY && mouseY < searchY + SEARCH_HEIGHT;
	}

	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!active()) return false;
		double x = event.x();
		double y = event.y();
		if (search != null && search.isMouseOver(x, y)) {
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
				search.setValue("");
			}
			setSearchFocused(true);
			search.mouseClicked(event, doubleClick);
			return true;
		}
		setSearchFocused(false);
		if (!contains(x, y)) return false;
		if (layoutCheatButton && inside(x, y, gridX, searchY, CHEAT_BUTTON, SEARCH_HEIGHT)) {
			if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) cheatMode = !cheatMode;
			return true;
		}
		int navRight = gridX + columns * CELL;
		if (inside(x, y, gridX, navY, 12, 17)) {
			changePage(-1);
			return true;
		}
		if (inside(x, y, navRight - 12, navY, 12, 17)) {
			changePage(1);
			return true;
		}
		ItemStack stack = stackAt(x, y);
		if (!stack.isEmpty()) {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.player != null && !minecraft.player.containerMenu.getCarried().isEmpty()) return true;
			RecipeViewerClient.clickStack(stack, event.button());
		}
		return true;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
		if (!contains(mouseX, mouseY) || scrollY == 0) return false;
		changePage(scrollY > 0 ? -1 : 1);
		return true;
	}

	public boolean searchFocused() {
		return active() && searchFocused;
	}

	/** Keys typed into a focused search box; Escape and Enter leave the box. */
	public boolean keyPressed(KeyEvent event) {
		if (!searchFocused()) return false;
		if (event.isEscape() || event.isConfirmation()) {
			setSearchFocused(false);
			return true;
		}
		search.keyPressed(event);
		return true;
	}

	public boolean charTyped(CharacterEvent event) {
		if (!searchFocused()) return false;
		search.charTyped(event);
		return true;
	}

	private void setSearchFocused(boolean focused) {
		searchFocused = focused;
		if (search != null && search.isFocused() != focused) search.setFocused(focused);
	}

	public void focusLost() {
		setSearchFocused(false);
	}

	private void changePage(int delta) {
		page = Math.floorMod(page + delta, pageCount());
	}

	private static boolean inside(double x, double y, int left, int top, int width, int height) {
		return x >= left && y >= top && x < left + width && y < top + height;
	}
}
