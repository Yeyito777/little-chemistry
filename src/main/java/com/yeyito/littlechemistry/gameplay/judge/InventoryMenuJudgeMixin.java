package com.yeyito.littlechemistry.gameplay.judge;

import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import com.yeyito.littlechemistry.crafting.CraftJudgeFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Make Recipe in the inventory's 2x2 grid (bare hands): judged like any station; inputs are never locked. */
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuJudgeMixin extends AbstractCraftingMenu implements AiRecipeMenuAccess {
	@Shadow @Final private Player owner;
	@Unique private int littleChemistry$clientRecipeState;

	protected InventoryMenuJudgeMixin(MenuType<?> menuType, int containerId, int width, int height) {
		super(menuType, containerId, width, height);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void littleChemistry$syncRecipeState(Inventory inventory, boolean active, Player owner, CallbackInfo callback) {
		this.addDataSlot(new DataSlot() {
			@Override
			public int get() {
				return littleChemistry$getRecipeState();
			}

			@Override
			public void set(int value) {
				littleChemistry$clientRecipeState = value;
			}
		});
	}

	@Override
	public int littleChemistry$getRecipeState() {
		if (owner instanceof ServerPlayer player && CraftJudgeFlow.enabled()) {
			return CraftJudgeFlow.handsState(player, (InventoryMenu)(Object)this, this.resultSlots.getItem(0));
		}
		return owner instanceof ServerPlayer ? EMPTY_OR_VALID : littleChemistry$clientRecipeState;
	}

	@Override
	public boolean littleChemistry$requestRecipe(ServerPlayer player) {
		return player == owner && CraftJudgeFlow.requestHands(player, (InventoryMenu)(Object)this);
	}

	@Override
	public boolean littleChemistry$isLockedRecipeSlot(int slotIndex) {
		return false;
	}
}
