package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.gameplay.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

/** Adds the Make Recipe button beside every vanilla workstation screen the AI can invent for. */
final class StationScreenButton {
	private static final Component MAKE = Component.translatable("button.little_chemistry.make_recipe");
	private static final Component MAKING = Component.translatable("button.little_chemistry.making_recipe");
	private static final Component APPLY = Component.translatable("button.little_chemistry.apply_recipe");
	private static final WidgetSprites SPRITES = new WidgetSprites(LittleChemistry.id("make_recipe"),
			LittleChemistry.id("make_recipe_disabled"), LittleChemistry.id("make_recipe_highlighted"));

	private StationScreenButton() {
	}

	static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container)
					|| !(container.getMenu() instanceof StationMenuAccess menu)) return;
			ImageButton button = new ImageButton(20, 20, SPRITES, pressed -> {
				if (client.gameMode != null) {
					client.gameMode.handleInventoryButtonClick(container.getMenu().containerId,
							AiRecipeMenuAccess.MAKE_RECIPE_BUTTON_ID);
				}
			}, MAKE);
			update(container, menu, button);
			Screens.getWidgets(screen).add(button);
			ScreenEvents.beforeExtract(screen).register((shown, graphics, mouseX, mouseY, delta) ->
					update(container, menu, button));
		});
	}

	private static void update(AbstractContainerScreen<?> screen, StationMenuAccess menu, ImageButton button) {
		int state = menu.littleChemistry$getRecipeState();
		AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor)screen;
		button.visible = state != AiRecipeMenuAccess.EMPTY_OR_VALID;
		button.active = state != AiRecipeMenuAccess.GENERATING;
		button.setPosition(bounds.littleChemistry$leftPos() + bounds.littleChemistry$imageWidth() + 4,
				bounds.littleChemistry$topPos() + 34);
		button.setTooltip(Tooltip.create(state == AiRecipeMenuAccess.GENERATING ? MAKING
				: state == StationMenuAccess.APPLY_RECIPE ? APPLY : MAKE));
	}
}
