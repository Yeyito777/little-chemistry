package com.yeyito.littlechemistry.crafting;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.ArrayList;
import java.util.List;

/** A vanilla result slot that spends exactly one of each input when an invented recipe's output is taken. */
final class StationResultSlot extends Slot {
	private final AbstractContainerMenu menu;
	private final Slot original;
	private final int[] inputs;

	StationResultSlot(AbstractContainerMenu menu, Slot original, int[] inputs) {
		super(original.container, original.getContainerSlot(), original.x, original.y);
		this.menu = menu;
		this.original = original;
		this.inputs = inputs;
		this.index = original.index;
	}

	@Override
	public boolean mayPlace(ItemStack stack) {
		return false;
	}

	@Override
	public boolean mayPickup(Player player) {
		return original.mayPickup(player);
	}

	@Override
	public void onTake(Player player, ItemStack carried) {
		if (!(player instanceof ServerPlayer serverPlayer)
				|| !((StationMenuAccess)menu).littleChemistry$showsAiResult()) {
			original.onTake(player, carried);
			return;
		}
		List<ItemStack> before = new ArrayList<>(inputs.length);
		for (int input : inputs) before.add(menu.slots.get(input).getItem().copy());
		original.onTake(player, carried);
		for (int position = 0; position < inputs.length; position++) {
			menu.slots.get(inputs[position]).set(spend(serverPlayer, before.get(position)));
		}
	}

	/** One unit fewer, leaving the item's crafting remainder in place or handing it to the player. */
	static ItemStack spend(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) return ItemStack.EMPTY;
		ItemStackTemplate remainder = com.yeyito.littlechemistry.content.DynamicContentObjects.craftingRemainder(stack);
		ItemStack rest = stack.copy();
		rest.shrink(1);
		if (remainder == null) return rest;
		if (rest.isEmpty()) return remainder.create();
		player.getInventory().placeItemBackInInventory(remainder.create(), Prediction.SERVER_ONLY);
		return rest;
	}

	@Override
	public ItemStack safeClone(Player player) {
		return original.safeClone(player);
	}
}
