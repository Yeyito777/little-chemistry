package com.yeyito.littlechemistry.client.hud;

import com.yeyito.littlechemistry.LittleChemistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.contents.TranslatableContents;

/** The pause menu's HUD Layout button, right of the Chemistry Tree and Ability Keys buttons beside Statistics. */
public final class HudEditorEntry {
	private HudEditorEntry() {
	}

	public static void initialize() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof PauseScreen pause) || !pause.showsPauseMenu() || client.player == null) return;
			AbstractWidget statistics = null;
			for (AbstractWidget widget : Screens.getWidgets(pause)) {
				if (widget.getMessage().getContents() instanceof TranslatableContents contents
						&& contents.getKey().equals("gui.stats")) {
					statistics = widget;
				}
			}
			if (statistics == null) return;
			SpriteIconButton button = SpriteIconButton.builder(HudEditorScreen.TITLE, pressed -> HudEditorScreen.open(), true)
					.width(20)
					.sprite(LittleChemistry.id("hud_layout"), 13, 13)
					.withTootip()
					.build();
			button.setPosition(statistics.getRight() + 52, statistics.getY());
			Screens.getWidgets(screen).add(button);
		});
	}
}
