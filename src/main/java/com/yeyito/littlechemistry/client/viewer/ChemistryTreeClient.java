package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Entry points to the Chemistry Tree: a key mapping, a pause menu button and a recipe viewer button. */
public final class ChemistryTreeClient {
	public static final KeyMapping TREE = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.little_chemistry.chemistry_tree", com.yeyito.littlechemistry.client.LittleChemistryKeys.CHEMISTRY_TREE, RecipeViewerClient.CATEGORY));

	private ChemistryTreeClient() {
	}

	public static void initialize() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (TREE.consumeClick()) {
				if (client.gui.screen() == null && client.player != null) ChemistryTreeScreen.open();
			}
		});
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> ChemistryTreeScreen.forget());
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof PauseScreen pause && pause.showsPauseMenu()) {
				// Beside Statistics, outside the two-column grid, so it never overlaps the vanilla buttons.
				AbstractWidget statistics = widgetWithKey(pause, "gui.stats");
				if (statistics == null) return;
				SpriteIconButton button = button();
				button.setPosition(statistics.getRight() + 4, statistics.getY());
				Screens.getWidgets(screen).add(button);
			} else if (screen instanceof RecipeViewerScreen) {
				SpriteIconButton button = button();
				button.setPosition(4, 4);
				Screens.getWidgets(screen).add(button);
			}
		});
	}

	private static SpriteIconButton button() {
		return SpriteIconButton.builder(ChemistryTreeScreen.TITLE, pressed -> ChemistryTreeScreen.open(), true)
				.width(20)
				.sprite(LittleChemistry.id("chemistry_tree"), 13, 13)
				.withTootip()
				.build();
	}

	private static AbstractWidget widgetWithKey(PauseScreen screen, String key) {
		for (AbstractWidget widget : Screens.getWidgets(screen)) {
			if (widget.getMessage().getContents() instanceof TranslatableContents contents && contents.getKey().equals(key)) {
				return widget;
			}
		}
		return null;
	}
}
