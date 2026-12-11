package com.yeyito.littlechemistry.mixin.judge;

import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;

/** A refusal barrier on a crafting result slot is information, never an item: nobody can take it. */
@Mixin(ResultSlot.class)
public abstract class ResultSlotRefusalMixin extends Slot {
	protected ResultSlotRefusalMixin(Container container, int slot, int x, int y) {
		super(container, slot, x, y);
	}

	@Override
	public boolean mayPickup(Player player) {
		return !WorkstationRecipeRejection.isDisplayStack(getItem()) && super.mayPickup(player);
	}
}
