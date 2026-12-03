package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.network.RecipeTransferPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Server side of the transfer button: validates the open station and moves the items through the menu's own slots. */
public final class RecipeTransferServer {
	// Not LittleChemistry.LOGGER: that would initialize the mod's registrations, which unit tests cannot.
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry");

	private RecipeTransferServer() {
	}

	public static boolean transfer(ServerPlayer player, RecipeTransferPayload payload) {
		if (player.isSpectator()) return false;
		AbstractContainerMenu menu = player.containerMenu;
		if (menu == null || menu.containerId != payload.containerId() || !menu.stillValid(player)) return false;
		ViewerSnapshot.Recipe recipe = RecipeViewerServer.sentRecipe(payload.revision(), payload.recipeId());
		if (recipe == null) return false;
		ViewerSnapshot.Category category = RecipeViewerServer.sentCategory(payload.revision(), recipe.category());
		RecipeTransfer.Target target = RecipeTransfer.target(menu, category, recipe);
		if (target == null) return false;
		return apply(menu, player.getInventory(), player, target, recipe, payload.max());
	}

	/** Plans on copies, then commits only a complete plan; anything a slot refuses rolls the whole transfer back. */
	static boolean apply(AbstractContainerMenu menu, Container inventory, Player player, RecipeTransfer.Target target,
			ViewerSnapshot.Recipe recipe, boolean max) {
		for (int slot : target.clear()) if (slot < 0 || slot >= menu.slots.size()) return false;
		if (inventory.getContainerSize() < RecipeTransferPlan.INVENTORY_SLOTS) return false;
		List<ItemStack> before = new ArrayList<>(RecipeTransferPlan.INVENTORY_SLOTS);
		for (int index = 0; index < RecipeTransferPlan.INVENTORY_SLOTS; index++) before.add(inventory.getItem(index).copy());
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, recipe, before, slots(menu, player), max);
		if (!plan.complete()) return false;

		Map<Integer, ItemStack> stationBefore = new LinkedHashMap<>();
		for (int slot : plan.slots().keySet()) stationBefore.put(slot, menu.getSlot(slot).getItem().copy());
		// Only touched inventory slots are replaced: a portable crafting table's carrier must stay the same object.
		List<Integer> changed = new ArrayList<>();
		for (int index = 0; index < RecipeTransferPlan.INVENTORY_SLOTS; index++) {
			if (!ItemStack.matches(inventory.getItem(index), plan.inventory().get(index))) changed.add(index);
		}
		for (int index : changed) inventory.setItem(index, plan.inventory().get(index).copy());
		for (Map.Entry<Integer, ItemStack> entry : plan.slots().entrySet()) {
			menu.getSlot(entry.getKey()).set(entry.getValue().copy());
		}
		boolean held = true;
		for (Map.Entry<Integer, ItemStack> entry : plan.slots().entrySet()) {
			if (!ItemStack.matches(menu.getSlot(entry.getKey()).getItem(), entry.getValue())) held = false;
		}
		if (!held) {
			for (int index : changed) inventory.setItem(index, before.get(index).copy());
			for (Map.Entry<Integer, ItemStack> entry : stationBefore.entrySet()) {
				menu.getSlot(entry.getKey()).set(entry.getValue().copy());
			}
			LOGGER.warn("Recipe transfer of {} into {} was refused by a slot and rolled back",
					recipe.id(), target.station());
			menu.broadcastChanges();
			return false;
		}
		inventory.setChanged();
		menu.broadcastChanges();
		return true;
	}

	static RecipeTransferPlan.Slots slots(AbstractContainerMenu menu, Player player) {
		return new RecipeTransferPlan.Slots() {
			@Override
			public ItemStack item(int slot) {
				return menu.getSlot(slot).getItem();
			}

			@Override
			public int capacity(int slot, ItemStack stack) {
				return menu.getSlot(slot).getMaxStackSize(stack);
			}

			@Override
			public boolean mayPlace(int slot, ItemStack stack) {
				return menu.getSlot(slot).mayPlace(stack);
			}

			@Override
			public boolean mayPickup(int slot) {
				Slot menuSlot = menu.getSlot(slot);
				return menuSlot.mayPickup(player);
			}
		};
	}
}
