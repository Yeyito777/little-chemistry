package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.StationTableWork;
import com.yeyito.littlechemistry.station.CraftingDepth;
import com.yeyito.littlechemistry.station.StationLadder;
import com.yeyito.littlechemistry.station.StationProfile;
import com.yeyito.littlechemistry.station.StationWorkMode;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/**
 * Little Chemistry's station ladder: the crafting table worked by hand (two crafts deep), the powered benches, the
 * assembler, and caps for the vanilla stations Make Recipe works in. Crafting depth counts every AI recipe.
 */
public final class LcStations {
	/** The 2x2 inventory grid: bare hands. */
	public static final String HANDS = "hands";

	private LcStations() {
	}

	public static void register() {
		StationLadder.register(StationProfile.of(HANDS, "bare hands (2x2 grid)", 0, StationWorkMode.MANUAL, 1, 1)
				.offLadder());
		StationLadder.alias("little_chemistry:hands", HANDS);
		StationLadder.register(StationProfile.of("minecraft:crafting_table", "Crafting Table", 0,
				StationWorkMode.MANUAL, 2, 1));
		for (LadderTier tier : LadderTier.values()) StationLadder.register(tier.profile());
		// Vanilla processing stations: they keep their own vanilla timing; only the cap applies to AI results.
		for (String station : new String[] {"furnace", "blast_furnace", "smoker", "brewing_stand", "anvil",
				"chipped_anvil", "damaged_anvil", "smithing_table", "stonecutter", "loom", "grindstone",
				"cartography_table", "enchanting_table"}) {
			StationLadder.register(StationProfile.of("minecraft:" + station, title(station), 0,
					StationWorkMode.AUTOMATED, 3, 1).offLadder());
		}
		// An AI workstation that declares no tier sits at the powered workbench's tier.
		StationLadder.workstationDefaults(1, StationWorkMode.AUTOMATED, 0);
		// Little Chemistry's own machines count as crafts too, so each rung is made on the one below it: the
		// dynamo, cable and powered workbench at the crafting table (cranked), the fabricator at the powered
		// workbench, the assembler at the fabricator.
		java.util.Map<String, Integer> machines = java.util.Map.of("little_chemistry:coal_dynamo", 1,
				"little_chemistry:copper_cable", 1, "little_chemistry:powered_workbench", 1,
				"little_chemistry:precision_fabricator", 3, "little_chemistry:assembler", 5);
		CraftingDepth.vanillaBaseline(id -> machines.getOrDefault(id.toString(), 0));
		CraftingDepth.addSource(sink -> {
			AiCraftingManager manager = AiCraftingManager.active();
			if (manager != null) manager.reportRecipes(sink);
		});
		LadderBlocks.register();
		PowerBlocks.register();
		LadderJudging.register();
		LadderCommands.register();
		ServerTickEvents.END_SERVER_TICK.register(StationTableWork::tick);
	}

	private static String title(String id) {
		StringBuilder title = new StringBuilder();
		for (String word : id.split("_")) {
			if (!title.isEmpty()) title.append(' ');
			title.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return title.toString();
	}
}
