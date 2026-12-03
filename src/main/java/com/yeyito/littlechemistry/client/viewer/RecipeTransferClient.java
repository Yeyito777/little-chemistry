package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.network.RecipeTransferPayload;
import com.yeyito.littlechemistry.viewer.RecipeTransfer;
import com.yeyito.littlechemistry.viewer.RecipeTransferPlan;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client half of the transfer button: whether a recipe fits the station screen the viewer was opened from, what the
 * inventory lacks for one craft, and the request sent to the server, which does the moving.
 */
public final class RecipeTransferClient {
	private static final Map<String, State> CACHE = new HashMap<>();
	private static long cacheTick = Long.MIN_VALUE;
	private static AbstractContainerMenu cacheMenu;

	private RecipeTransferClient() {
	}

	/** {@code missing} holds recipe input indices; empty means the transfer can go ahead. */
	public record State(Set<Integer> missing, List<Component> tooltip) {
		public boolean ready() {
			return missing.isEmpty();
		}
	}

	/** The button state for a recipe, or null when it has no button because it does not go into the open station. */
	public static State state(Screen parent, ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
		AbstractContainerMenu menu = menu(parent);
		if (menu == null || category == null) return null;
		Minecraft minecraft = Minecraft.getInstance();
		long tick = minecraft.level == null ? 0 : minecraft.level.getGameTime();
		if (tick != cacheTick || menu != cacheMenu) {
			CACHE.clear();
			cacheTick = tick;
			cacheMenu = menu;
		}
		String key = recipe.category() + "\n" + recipe.id();
		if (CACHE.containsKey(key)) return CACHE.get(key);
		State state = compute(menu, category, recipe);
		CACHE.put(key, state);
		return state;
	}

	private static State compute(AbstractContainerMenu menu, ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
		RecipeTransfer.Target target = RecipeTransfer.target(menu, category, recipe);
		if (target == null) return null;
		Minecraft minecraft = Minecraft.getInstance();
		List<ItemStack> inventory = new ArrayList<>(RecipeTransferPlan.INVENTORY_SLOTS);
		for (int index = 0; index < RecipeTransferPlan.INVENTORY_SLOTS; index++) {
			inventory.add(minecraft.player.getInventory().getItem(index));
		}
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, recipe, inventory, slots(menu), false);
		return switch (plan.problem()) {
			case NONE -> new State(Set.of(), List.of(Component.literal("Move items")));
			case MISSING -> new State(Set.copyOf(plan.missing()), missingTooltip(recipe, plan.missing()));
			case INVENTORY_FULL -> new State(Set.of(-1), List.of(Component.literal("Inventory full")
					.withStyle(ChatFormatting.RED)));
			case LOCKED -> new State(Set.of(-1), List.of(Component.literal("Station busy").withStyle(ChatFormatting.RED)));
		};
	}

	private static List<Component> missingTooltip(ViewerSnapshot.Recipe recipe, List<Integer> missing) {
		Map<String, Integer> counts = new LinkedHashMap<>();
		Map<String, Component> names = new LinkedHashMap<>();
		for (int input : missing) {
			ViewerSnapshot.Slot slot = recipe.inputs().get(input);
			if (slot.isEmpty()) continue;
			Component name = slot.stacks().getFirst().getHoverName();
			String key = name.getString();
			names.putIfAbsent(key, name);
			counts.merge(key, Math.max(1, slot.count()), Integer::sum);
		}
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal("Missing items").withStyle(ChatFormatting.RED));
		for (Map.Entry<String, Component> entry : names.entrySet()) {
			int count = counts.get(entry.getKey());
			lines.add(Component.literal(count > 1 ? count + " × " : "").append(entry.getValue())
					.withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	/** Asks the server to fill the station; the viewer then closes back to it, as JEI does. */
	public static void transfer(Screen parent, ViewerSnapshot.Recipe recipe, boolean max) {
		AbstractContainerMenu menu = menu(parent);
		if (menu == null || !ClientPlayNetworking.canSend(RecipeTransferPayload.TYPE)) return;
		ClientPlayNetworking.send(new RecipeTransferPayload(menu.containerId, ClientRecipeIndex.get().revision(),
				recipe.id(), max));
		CACHE.clear();
	}

	/** The station menu behind the viewer, only while it is still the player's open menu. */
	private static AbstractContainerMenu menu(Screen parent) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!(parent instanceof AbstractContainerScreen<?> screen) || minecraft.player == null) return null;
		AbstractContainerMenu menu = screen.getMenu();
		if (minecraft.player.containerMenu != menu || RecipeTransfer.Station.of(menu) == null) return null;
		if (!ClientPlayNetworking.canSend(RecipeTransferPayload.TYPE)) return null;
		return menu;
	}

	private static RecipeTransferPlan.Slots slots(AbstractContainerMenu menu) {
		return new RecipeTransferPlan.Slots() {
			@Override
			public ItemStack item(int slot) {
				return menu.getSlot(slot).getItem();
			}

			@Override
			public int capacity(int slot, ItemStack stack) {
				return menu.getSlot(slot).getMaxStackSize(stack);
			}

			/** Client slots do not know server-only rules (generated workstation hooks); the server checks again. */
			@Override
			public boolean mayPlace(int slot, ItemStack stack) {
				return true;
			}

			@Override
			public boolean mayPickup(int slot) {
				return true;
			}
		};
	}
}
