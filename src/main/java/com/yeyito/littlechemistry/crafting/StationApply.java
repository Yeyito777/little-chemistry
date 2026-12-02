package com.yeyito.littlechemistry.crafting;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Payment for applying an invented recipe at a station without a result slot. */
public final class StationApply {
	private StationApply() {
	}

	public static boolean payLevel(ServerPlayer player) {
		if (player.hasInfiniteMaterials()) return true;
		if (player.experienceLevel < 1) {
			player.sendSystemMessage(AiCraftingManager.error("This costs one experience level."));
			return false;
		}
		player.giveExperienceLevels(-1);
		return true;
	}

	public static ItemStack spend(ServerPlayer player, ItemStack stack) {
		return StationResultSlot.spend(player, stack);
	}
}
