package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole;
import com.yeyito.littlechemistry.crafting.DynamicWorkstationMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.inventory.StonecutterMenu;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The one mapping from a viewer recipe to the open station's menu slots, used by the client to decide whether a
 * recipe gets a transfer button and by the server to move the items. Recipe input order follows
 * {@link ViewerSnapshot.Layout}; menu slot indices are the vanilla menus' own.
 */
public final class RecipeTransfer {
	/** Most crafts one transfer may stage; slot capacities usually stop it sooner. */
	public static final int MAX_CRAFTS = 64;

	private RecipeTransfer() {
	}

	/** The container menus a recipe can be moved into. */
	public enum Station {
		CRAFTING_TABLE(List.of(ViewerSnapshotBuilder.CRAFTING, ViewerSnapshotBuilder.AI_CRAFTING), MAX_CRAFTS),
		INVENTORY_GRID(List.of(ViewerSnapshotBuilder.CRAFTING, ViewerSnapshotBuilder.AI_CRAFTING), MAX_CRAFTS),
		FURNACE(List.of(ViewerSnapshotBuilder.SMELTING, ViewerSnapshotBuilder.AI_SMELTING), MAX_CRAFTS, 0),
		BLAST_FURNACE(List.of(ViewerSnapshotBuilder.BLASTING, ai("blasting")), MAX_CRAFTS, 0),
		SMOKER(List.of(ViewerSnapshotBuilder.SMOKING, ai("smoking")), MAX_CRAFTS, 0),
		// Bottles 0-2, reagent 3; the fuel slot (4) is left alone.
		BREWING_STAND(List.of(ViewerSnapshotBuilder.BREWING, ai("brewing")), 3),
		SMITHING_TABLE(List.of(ViewerSnapshotBuilder.SMITHING, ai("smithing")), MAX_CRAFTS, 0, 1, 2),
		ANVIL(List.of(ViewerSnapshotBuilder.ANVIL, ai("anvil")), 1, 0, 1),
		GRINDSTONE(List.of(ViewerSnapshotBuilder.GRINDSTONE, ai("grindstone")), 1, 0, 1),
		STONECUTTER(List.of(ViewerSnapshotBuilder.STONECUTTING, ai("stonecutter")), MAX_CRAFTS, 0),
		LOOM(List.of(ai("loom")), MAX_CRAFTS, 0, 1, 2),
		CARTOGRAPHY_TABLE(List.of(ai("cartography")), MAX_CRAFTS, 0, 1),
		ENCHANTING_TABLE(List.of(ai("enchanting")), 1, 0, 1),
		WORKSTATION(List.of(), MAX_CRAFTS);

		private final List<String> categories;
		private final int maxCrafts;
		private final int[] inputs;

		Station(List<String> categories, int maxCrafts, int... inputs) {
			this.categories = categories;
			this.maxCrafts = maxCrafts;
			this.inputs = inputs;
		}

		public boolean accepts(String category) {
			return categories.contains(category);
		}

		/** The station behind an open menu, or null when recipes cannot be moved into it. */
		public static Station of(AbstractContainerMenu menu) {
			if (menu instanceof CraftingMenu) return CRAFTING_TABLE;
			if (menu instanceof InventoryMenu) return INVENTORY_GRID;
			if (menu instanceof FurnaceMenu) return FURNACE;
			if (menu instanceof BlastFurnaceMenu) return BLAST_FURNACE;
			if (menu instanceof SmokerMenu) return SMOKER;
			if (menu instanceof BrewingStandMenu) return BREWING_STAND;
			if (menu instanceof SmithingMenu) return SMITHING_TABLE;
			if (menu instanceof AnvilMenu) return ANVIL;
			if (menu instanceof GrindstoneMenu) return GRINDSTONE;
			if (menu instanceof StonecutterMenu) return STONECUTTER;
			if (menu instanceof LoomMenu) return LOOM;
			if (menu instanceof CartographyTableMenu) return CARTOGRAPHY_TABLE;
			if (menu instanceof EnchantmentMenu) return ENCHANTING_TABLE;
			if (menu instanceof DynamicWorkstationMenu) return WORKSTATION;
			return null;
		}
	}

	private static String ai(String station) {
		return ViewerSnapshotBuilder.AI_STATION_PREFIX + station;
	}

	/**
	 * One recipe input going into one menu slot. A {@code single} placement takes the input's count once whatever the
	 * number of crafts (a kept tool, the brewing reagent); others take count × crafts. A placement is used only from
	 * {@code minCrafts} crafts on, which is how extra brewing bottles are added.
	 */
	public record Placement(int slot, int input, boolean single, int minCrafts) {
		public int amount(int count, int crafts) {
			if (crafts < minCrafts) return 0;
			return single ? count : count * crafts;
		}
	}

	/** Where a recipe's inputs go in a menu, plus every input slot emptied first so nothing stray spoils the recipe. */
	public record Target(Station station, List<Placement> placements, List<Integer> clear, int maxCrafts) {
		public Target {
			placements = List.copyOf(placements);
			clear = List.copyOf(clear);
		}
	}

	/** Target for a live menu; null when the recipe does not belong in it. */
	public static Target target(AbstractContainerMenu menu, ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
		Station station = Station.of(menu);
		if (station == null) return null;
		if (station == Station.WORKSTATION) {
			DynamicWorkstationMenu workstation = (DynamicWorkstationMenu) menu;
			return target(station, workstation.workstationName(), workstation.specification().slots(), category, recipe);
		}
		return target(station, null, null, category, recipe);
	}

	/**
	 * Target for a station; {@code workstationName} and {@code workstationSlots} describe the open generated workstation
	 * and are ignored for vanilla stations.
	 */
	public static Target target(Station station, String workstationName, List<DynamicWorkstationSlot> workstationSlots,
			ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
		if (station == null || category == null || recipe == null || !category.id().equals(recipe.category())) return null;
		if (station == Station.WORKSTATION) return workstation(workstationName, workstationSlots, category, recipe);
		if (!station.accepts(category.id())) return null;
		return switch (station) {
			case CRAFTING_TABLE -> grid(station, 3, recipe);
			case INVENTORY_GRID -> grid(station, 2, recipe);
			case BREWING_STAND -> brewing(recipe);
			default -> fixed(station, recipe);
		};
	}

	/** Shaped recipes keep their shape from the top-left corner; shapeless ones fill the grid in order. */
	private static Target grid(Station station, int size, ViewerSnapshot.Recipe recipe) {
		List<Placement> placements = new ArrayList<>();
		if (recipe.shapeless()) {
			int next = 0;
			for (int input = 0; input < recipe.inputs().size(); input++) {
				ViewerSnapshot.Slot slot = recipe.inputs().get(input);
				if (slot.isEmpty()) continue;
				if (next >= size * size) return null;
				placements.add(new Placement(1 + next++, input, keeps(slot), 1));
			}
		} else {
			if (recipe.width() > size || recipe.height() > size || recipe.width() * recipe.height() < recipe.inputs().size()) {
				return null;
			}
			for (int input = 0; input < recipe.inputs().size(); input++) {
				ViewerSnapshot.Slot slot = recipe.inputs().get(input);
				if (slot.isEmpty()) continue;
				int row = input / recipe.width();
				int column = input % recipe.width();
				placements.add(new Placement(1 + row * size + column, input, keeps(slot), 1));
			}
		}
		if (placements.isEmpty()) return null;
		List<Integer> clear = new ArrayList<>();
		for (int slot = 1; slot <= size * size; slot++) clear.add(slot);
		return new Target(station, placements, clear, station.maxCrafts);
	}

	/** [reagent, base, fuel?]: one reagent brews every bottle, so more crafts add bottles rather than reagents. */
	private static Target brewing(ViewerSnapshot.Recipe recipe) {
		if (recipe.inputs().size() < 2 || recipe.inputs().get(0).isEmpty() || recipe.inputs().get(1).isEmpty()) return null;
		List<Placement> placements = List.of(new Placement(3, 0, true, 1), new Placement(0, 1, true, 1),
				new Placement(1, 1, true, 2), new Placement(2, 1, true, 3));
		return new Target(Station.BREWING_STAND, placements, List.of(0, 1, 2, 3), Station.BREWING_STAND.maxCrafts);
	}

	private static Target fixed(Station station, ViewerSnapshot.Recipe recipe) {
		if (recipe.inputs().size() > station.inputs.length) return null;
		List<Placement> placements = new ArrayList<>();
		for (int input = 0; input < recipe.inputs().size(); input++) {
			ViewerSnapshot.Slot slot = recipe.inputs().get(input);
			if (!slot.isEmpty()) placements.add(new Placement(station.inputs[input], input, keeps(slot), 1));
		}
		if (placements.isEmpty()) return null;
		List<Integer> clear = new ArrayList<>();
		for (int slot : station.inputs) clear.add(slot);
		return new Target(station, placements, clear, station.maxCrafts);
	}

	/**
	 * Inputs go to the slots their IDs name. Input and catalyst slots are emptied first; fuel and other slots are left
	 * alone unless the recipe uses them.
	 */
	private static Target workstation(String workstationName, List<DynamicWorkstationSlot> slots,
			ViewerSnapshot.Category category, ViewerSnapshot.Recipe recipe) {
		if (workstationName == null || slots == null || category.workstation().isEmpty()
				|| !category.workstation().equals(workstationName)
				|| !category.id().equals(ViewerSnapshotBuilder.WORKSTATION_PREFIX + workstationName)) {
			return null;
		}
		List<Placement> placements = new ArrayList<>();
		Set<Integer> clear = new LinkedHashSet<>();
		for (int index = 0; index < slots.size(); index++) {
			DynamicWorkstationSlotRole role = slots.get(index).role();
			if (role == DynamicWorkstationSlotRole.INPUT || role == DynamicWorkstationSlotRole.CATALYST) clear.add(index);
		}
		for (int input = 0; input < recipe.inputs().size(); input++) {
			ViewerSnapshot.Slot slot = recipe.inputs().get(input);
			if (slot.isEmpty()) continue;
			int index = indexOf(slots, slot.slotId());
			if (index < 0 || !slots.get(index).role().capturesRecipeInput()) return null;
			placements.add(new Placement(index, input, keeps(slot), 1));
			clear.add(index);
		}
		if (placements.isEmpty()) return null;
		return new Target(Station.WORKSTATION, placements, new ArrayList<>(clear), Station.WORKSTATION.maxCrafts);
	}

	private static int indexOf(List<DynamicWorkstationSlot> slots, String id) {
		for (int index = 0; index < slots.size(); index++) {
			if (slots.get(index).id().equals(id)) return index;
		}
		return -1;
	}

	/** Kept and damaged ingredients survive each craft, so one is enough for any number of crafts. */
	private static boolean keeps(ViewerSnapshot.Slot slot) {
		return slot.use() == ViewerSnapshot.Use.KEEP || slot.use() == ViewerSnapshot.Use.DAMAGE;
	}
}
