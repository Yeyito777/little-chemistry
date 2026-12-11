package com.yeyito.littlechemistry.gameplay.judge;

import com.yeyito.littlechemistry.crafting.CraftJudgeFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every crafting-grid result (tables and the 2x2 inventory grid): recipes are matched knowing whether the grid is bare
 * hands, and a refused grid shows its refusal barrier on the result slot until its contents change.
 */
@Mixin(CraftingMenu.class)
public abstract class CraftingGridJudgeMixin {
	@Inject(method = "slotChangedCraftingGrid", at = @At("HEAD"))
	private static void littleChemistry$enterGrid(AbstractContainerMenu menu, ServerLevel level, Player player,
			CraftingContainer craftSlots, ResultContainer resultSlots, RecipeHolder<CraftingRecipe> recipeHint,
			CallbackInfo callback) {
		CraftJudgeFlow.enterGrid(menu instanceof InventoryMenu);
	}

	@Inject(method = "slotChangedCraftingGrid", at = @At("RETURN"))
	private static void littleChemistry$showRefusal(AbstractContainerMenu menu, ServerLevel level, Player player,
			CraftingContainer craftSlots, ResultContainer resultSlots, RecipeHolder<CraftingRecipe> recipeHint,
			CallbackInfo callback) {
		CraftJudgeFlow.exitGrid();
		if (!resultSlots.getItem(0).isEmpty()) return;
		ItemStack refusal = CraftJudgeFlow.refusal(craftSlots);
		if (!refusal.isEmpty()) {
			resultSlots.setItem(0, refusal);
			return;
		}
		// A made goal's exact produce: install it and recompute once, so it shows like any recipe.
		if (!LIVE.get() && CraftJudgeFlow.installLiveProduce(menu, level, craftSlots)) {
			LIVE.set(true);
			try {
				slotChangedCraftingGrid(menu, level, player, craftSlots, resultSlots, null);
			} finally {
				LIVE.set(false);
			}
		}
	}

	@Unique
	private static final ThreadLocal<Boolean> LIVE = ThreadLocal.withInitial(() -> false);

	@Shadow
	protected static void slotChangedCraftingGrid(AbstractContainerMenu menu, ServerLevel level, Player player,
			CraftingContainer craftSlots, ResultContainer resultSlots, RecipeHolder<CraftingRecipe> recipeHint) {
		throw new AssertionError();
	}
}
