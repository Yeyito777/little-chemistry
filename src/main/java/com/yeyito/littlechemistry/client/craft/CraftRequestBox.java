package com.yeyito.littlechemistry.client.craft;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.client.DynamicWorkstationScreen;
import com.yeyito.littlechemistry.client.judge.JudgeClient;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.gameplay.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

/**
 * The plain request box above crafting tables, the inventory's 2x2 grid and generated workstations: what the player
 * types is the request the next Make Recipe carries (Enter asks at once). Also adds Make Recipe to the 2x2 grid.
 * Deliberately vanilla-looking; the UI lane restyles it.
 */
public final class CraftRequestBox {
	private static final Component HINT = Component.literal("What do you want? (blank: surprise)");
	private static final Component MAKE = Component.translatable("button.little_chemistry.make_recipe");
	private static final Component MAKING = Component.translatable("button.little_chemistry.making_recipe");
	private static final WidgetSprites SPRITES = new WidgetSprites(LittleChemistry.id("make_recipe"),
			LittleChemistry.id("make_recipe_disabled"), LittleChemistry.id("make_recipe_highlighted"));

	private CraftRequestBox() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof CraftingScreen || screen instanceof InventoryScreen
					|| screen instanceof DynamicWorkstationScreen)) return;
			AbstractContainerScreen<?> container = (AbstractContainerScreen<?>)screen;
			if (!(container.getMenu() instanceof AiRecipeMenuAccess menu)) return;
			AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor)screen;
			int containerId = container.getMenu().containerId;
			EditBox box = new EditBox(client.font, bounds.littleChemistry$leftPos(), bounds.littleChemistry$topPos() - 18,
					bounds.littleChemistry$imageWidth(), 14, HINT);
			box.setMaxLength(JudgeText.MAX_REQUEST);
			box.setHint(HINT);
			box.setValue(JudgeClient.draft(containerId));
			box.setResponder(text -> JudgeClient.setDraft(containerId, text));
			Screens.getWidgets(screen).add(box);
			ScreenEvents.beforeExtract(screen).register((shown, graphics, mouseX, mouseY, delta) ->
					box.setPosition(bounds.littleChemistry$leftPos(), bounds.littleChemistry$topPos() - 18));
			ScreenKeyboardEvents.allowKeyPress(screen).register((current, event) -> {
				if (!box.isFocused()) return true;
				if (event.isEscape()) {
					box.setFocused(false);
					return true;
				}
				if (event.isConfirmation()) {
					makeRecipe(client, containerId, menu);
					return false;
				}
				box.keyPressed(event);
				return false;
			});
			if (screen instanceof InventoryScreen) addHandsButton(client, container, menu, bounds);
		});
	}

	private static void makeRecipe(Minecraft client, int containerId, AiRecipeMenuAccess menu) {
		// Same as Make, even on an empty grid (then the judge says what the request takes); not while generating.
		if (menu.littleChemistry$getRecipeState() == AiRecipeMenuAccess.GENERATING) {
			JudgeClient.sendDraft(containerId);
			return;
		}
		if (client.gameMode != null) client.gameMode.handleInventoryButtonClick(containerId, AiRecipeMenuAccess.MAKE_RECIPE_BUTTON_ID);
	}

	private static void addHandsButton(Minecraft client, AbstractContainerScreen<?> screen, AiRecipeMenuAccess menu,
			AbstractContainerScreenAccessor bounds) {
		ImageButton button = new ImageButton(20, 20, SPRITES, pressed -> makeRecipe(client, screen.getMenu().containerId, menu),
				MAKE);
		Screens.getWidgets(screen).add(button);
		Runnable update = () -> {
			int state = menu.littleChemistry$getRecipeState();
			boolean asking = !JudgeClient.draft(screen.getMenu().containerId).isBlank();
			button.visible = state != AiRecipeMenuAccess.EMPTY_OR_VALID || asking;
			button.active = state != AiRecipeMenuAccess.GENERATING;
			button.setPosition(bounds.littleChemistry$leftPos() + bounds.littleChemistry$imageWidth() + 4,
					bounds.littleChemistry$topPos() + 34);
			button.setTooltip(Tooltip.create(state == AiRecipeMenuAccess.GENERATING ? MAKING : MAKE));
		};
		update.run();
		ScreenEvents.beforeExtract(screen).register((shown, graphics, mouseX, mouseY, delta) -> update.run());
	}
}
