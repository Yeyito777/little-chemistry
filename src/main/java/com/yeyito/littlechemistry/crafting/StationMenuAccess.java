package com.yeyito.littlechemistry.crafting;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** A vanilla workstation menu that can ask the AI for a recipe. Its inputs are never locked. */
public interface StationMenuAccess extends AiRecipeMenuAccess {
	/** Enchanting tables have no result slot: a known recipe is applied with the same button. */
	int APPLY_RECIPE = 3;

	StationMenuState littleChemistry$stationState();

	VanillaStation littleChemistry$station();

	/** Current input stacks in {@link VanillaStation#slots()} order; empty stacks for empty slots. */
	List<ItemStack> littleChemistry$stationInputs();

	/** True when vanilla already gives these inputs a result, so nothing needs inventing. */
	boolean littleChemistry$vanillaHandles();

	/** Recomputes the result after the recipe book changed. */
	void littleChemistry$refreshStation();

	/** True while the result slot shows an invented recipe's output. */
	default boolean littleChemistry$showsAiResult() {
		return false;
	}

	@Override
	default int littleChemistry$getRecipeState() {
		return littleChemistry$stationState().get();
	}

	@Override
	default boolean littleChemistry$requestRecipe(ServerPlayer player) {
		AiCraftingManager manager = AiCraftingManager.active();
		return manager != null && manager.stations().request(player, this);
	}

	@Override
	default boolean littleChemistry$isLockedRecipeSlot(int slotIndex) {
		return false;
	}
}
