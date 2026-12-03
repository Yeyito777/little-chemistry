package com.yeyito.littlechemistry.inventory;

import com.yeyito.littlechemistry.network.SortInventoryPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The inventory sort button: merges equal stacks and orders a storage section (a chest's slots, or the player's main
 * inventory without the hotbar). The client uses the same section rule to place its buttons; the server sorts.
 */
public final class InventorySorting {
	/** Marks a mod slot that behaves like plain storage and may be sorted. */
	public interface SortableSlot {
	}

	private static final int MIN_SECTION_SLOTS = 9;
	private static final Comparator<ItemStack> ORDER = Comparator
			.comparingInt((ItemStack stack) -> BuiltInRegistries.ITEM.getId(stack.getItem()))
			.thenComparing(stack -> stack.getHoverName().getString())
			.thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed());

	private InventorySorting() {
	}

	public static void initialize() {
		PayloadTypeRegistry.serverboundPlay().register(SortInventoryPayload.TYPE, SortInventoryPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SortInventoryPayload.TYPE, (payload, context) -> {
			Player player = context.player();
			AbstractContainerMenu menu = player.containerMenu;
			if (player.isSpectator() || menu.containerId != payload.containerId() || !menu.stillValid(player)) return;
			if (payload.slot() < 0 || payload.slot() >= menu.slots.size()) return;
			sort(menu, section(menu, menu.getSlot(payload.slot())), player);
		});
	}

	/** Every slot of the anchor's storage section, or an empty list when that section is not sortable. */
	public static List<Slot> section(AbstractContainerMenu menu, Slot anchor) {
		if (!plain(anchor) || !inSection(anchor)) return List.of();
		Container container = anchor.container;
		List<Slot> slots = new ArrayList<>();
		for (Slot slot : menu.slots) {
			if (slot.container == container && plain(slot) && inSection(slot)) slots.add(slot);
		}
		return slots.size() >= MIN_SECTION_SLOTS ? slots : List.of();
	}

	/** Player inventory: main 27 only (the hotbar keeps its layout). Other containers: all of their storage slots. */
	private static boolean inSection(Slot slot) {
		if (!(slot.container instanceof Inventory)) return true;
		int index = slot.getContainerSlot();
		return index >= 9 && index < 36;
	}

	private static boolean plain(Slot slot) {
		if (slot.container instanceof CraftingContainer) return false;
		Class<?> type = slot.getClass();
		return type == Slot.class || type == ShulkerBoxSlot.class || slot instanceof SortableSlot;
	}

	/** Sorts a section in place; does nothing unless every stack can leave its slot and fit its new one. */
	public static boolean sort(AbstractContainerMenu menu, List<Slot> section, Player player) {
		if (section.isEmpty()) return false;
		List<ItemStack> stacks = new ArrayList<>(section.size());
		for (Slot slot : section) {
			ItemStack stack = slot.getItem();
			if (!stack.isEmpty() && !slot.mayPickup(player)) return false;
			stacks.add(stack.copy());
		}
		List<ItemStack> sorted = sorted(stacks);
		if (sorted.size() > section.size()) return false;
		for (int index = 0; index < sorted.size(); index++) {
			ItemStack stack = sorted.get(index);
			Slot slot = section.get(index);
			if (!slot.mayPlace(stack) || stack.getCount() > slot.getMaxStackSize(stack)) return false;
		}
		for (int index = 0; index < section.size(); index++) {
			section.get(index).set(index < sorted.size() ? sorted.get(index) : ItemStack.EMPTY);
		}
		menu.broadcastChanges();
		return true;
	}

	/** Equal stacks merged up to their stack size, then ordered by item, name, and count. */
	public static List<ItemStack> sorted(List<ItemStack> stacks) {
		List<ItemStack> merged = new ArrayList<>();
		for (ItemStack stack : stacks) {
			if (stack.isEmpty()) continue;
			ItemStack rest = stack.copy();
			for (ItemStack target : merged) {
				if (rest.isEmpty()) break;
				if (!ItemStack.isSameItemSameComponents(target, rest)) continue;
				int moved = Math.min(rest.getCount(), target.getMaxStackSize() - target.getCount());
				if (moved <= 0) continue;
				target.grow(moved);
				rest.shrink(moved);
			}
			if (!rest.isEmpty()) merged.add(rest);
		}
		merged.sort(ORDER);
		return merged;
	}
}
