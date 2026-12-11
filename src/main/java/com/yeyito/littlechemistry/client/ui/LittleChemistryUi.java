package com.yeyito.littlechemistry.client.ui;

import com.yeyito.littlechemistry.LootTintPalette;

/** Little Chemistry's own look on the client: Loot Tint rarity, and the crafting/station screens. */
public final class LittleChemistryUi {
	private LittleChemistryUi() {
	}

	public static void initialize() {
		LootTintPalette.install();
		LootTintTooltips.register();
		CraftPanelSamples.installIfAsked();
		CraftPanel.addSource(new StationWorkSource());
		CraftPanel.addSource(new JudgeSource());
		SideDock.register();
	}
}
