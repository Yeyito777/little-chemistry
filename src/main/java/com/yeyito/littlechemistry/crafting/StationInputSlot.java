package com.yeyito.littlechemistry.crafting;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** A vanilla workstation input that accepts any hand-placed item; shift-click keeps vanilla's own rules. */
final class StationInputSlot extends Slot {
	private final AbstractContainerMenu menu;
	private final Slot original;

	StationInputSlot(AbstractContainerMenu menu, Slot original) {
		super(original.container, original.getContainerSlot(), original.x, original.y);
		this.menu = menu;
		this.original = original;
		this.index = original.index;
	}

	@Override
	public boolean mayPlace(ItemStack stack) {
		return !((QuickMoveAware)menu).littleChemistry$isQuickMoving() || original.mayPlace(stack);
	}

	@Override
	public boolean mayPickup(Player player) {
		return original.mayPickup(player);
	}

	@Override
	public void onTake(Player player, ItemStack carried) {
		original.onTake(player, carried);
	}

	@Override
	public int getMaxStackSize() {
		return original.getMaxStackSize();
	}

	@Override
	public Identifier getNoItemIcon() {
		return original.getNoItemIcon();
	}
}
