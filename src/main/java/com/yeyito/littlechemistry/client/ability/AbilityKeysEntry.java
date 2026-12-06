package com.yeyito.littlechemistry.client.ability;

import com.yeyito.littlechemistry.LittleChemistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Ways into {@link AbilityKeysScreen}: a button on vanilla's Key Binds screen and one in the pause menu's Little Chemistry row. */
final class AbilityKeysEntry {
	private AbilityKeysEntry() {
	}

	static void initialize() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof KeyBindsScreen keyBinds) {
				int buttonWidth = Math.max(60, client.font.width(AbilityKeysScreen.TITLE) + 12);
				Button button = Button.builder(AbilityKeysScreen.TITLE, pressed -> AbilityKeysScreen.open())
						.bounds(width - buttonWidth - 6, (keyBinds.layout.getHeaderHeight() - 20) / 2, buttonWidth, 20)
						.build();
				Screens.getWidgets(screen).add(button);
			} else if (screen instanceof PauseScreen pause && pause.showsPauseMenu() && client.player != null) {
				// Right of the Chemistry Tree button beside Statistics (ChemistryTreeClient).
				AbstractWidget statistics = widgetWithKey(pause, "gui.stats");
				if (statistics == null) return;
				SpriteIconButton button = SpriteIconButton.builder(AbilityKeysScreen.TITLE, pressed -> AbilityKeysScreen.open(), true)
						.width(20)
						.sprite(LittleChemistry.id("ability_keys"), 13, 13)
						.withTootip()
						.build();
				button.setPosition(statistics.getRight() + 28, statistics.getY());
				Screens.getWidgets(screen).add(button);
			}
		});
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
