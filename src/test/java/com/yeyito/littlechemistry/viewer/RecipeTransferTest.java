package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlot;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RecipeTransferTest {
	private static net.minecraft.core.component.DataComponentType<Identifier> previousContentId;
	private static ViewerSnapshot.Category CRAFTING;
	private static ViewerSnapshot.Category AI_CRAFTING;
	private static ViewerSnapshot.Recipe STICKS;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.ACACIA_PLANKS, Items.JUNGLE_PLANKS, Items.BONE, Items.ANDESITE, Items.RAW_GOLD,
				Items.SUGAR, Items.HONEY_BOTTLE, Items.SADDLE, Items.GRAVEL, Items.FEATHER, Items.GLOWSTONE_DUST,
				Items.GOLD_INGOT, Items.CLAY_BALL)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				int max = item == Items.SADDLE ? 1 : item == Items.HONEY_BOTTLE ? 16 : 64;
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, max).build());
			}
		}
		// Items no other test binds, since component binding is global and first come first served.
		// Stand-in for the mod's registered content-id component (registries are frozen in unit tests).
		previousContentId = DynamicContentObjects.CONTENT_ID;
		DynamicContentObjects.CONTENT_ID = DataComponents.ITEM_MODEL;
		CRAFTING = category(ViewerSnapshotBuilder.CRAFTING, ViewerSnapshot.Layout.CRAFTING);
		AI_CRAFTING = category(ViewerSnapshotBuilder.AI_CRAFTING, ViewerSnapshot.Layout.CRAFTING);
		STICKS = recipe(ViewerSnapshotBuilder.CRAFTING, 1, 2, slot(Items.ACACIA_PLANKS), slot(Items.ACACIA_PLANKS));
	}

	@AfterAll
	static void restore() {
		DynamicContentObjects.CONTENT_ID = previousContentId;
	}

	// ---- slot mapping ----

	private static ViewerSnapshot.Category category(String id, ViewerSnapshot.Layout layout) {
		return new ViewerSnapshot.Category(id, id, layout, ItemStack.EMPTY, List.of(), "");
	}

	private static ViewerSnapshot.Slot slot(Item item) {
		return ViewerSnapshot.Slot.of(List.of(new ItemStack(item)));
	}

	private static ViewerSnapshot.Recipe recipe(String category, int width, int height, ViewerSnapshot.Slot... inputs) {
		return new ViewerSnapshot.Recipe("test:" + category + width + height, category, width, height, List.of(inputs),
				List.of(slot(Items.BONE)), 0, 0.0F, "");
	}

	private static List<Integer> slots(RecipeTransfer.Target target) {
		return target.placements().stream().map(RecipeTransfer.Placement::slot).toList();
	}

	private static RecipeTransfer.Target target(RecipeTransfer.Station station, ViewerSnapshot.Category category,
			ViewerSnapshot.Recipe recipe) {
		return RecipeTransfer.target(station, null, null, category, recipe);
	}


	@Test
	void shapedRecipesKeepTheirShapeFromTheTopLeft() {
		ViewerSnapshot.Slot plank = slot(Items.ACACIA_PLANKS);
		// 2x2 crafting table recipe: rows of the 3x3 grid start at slots 1, 4, 7.
		ViewerSnapshot.Recipe square = recipe(CRAFTING.id(), 2, 2, plank, plank, plank, plank);
		assertEquals(List.of(1, 2, 4, 5), slots(target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, square)));
		assertEquals(List.of(1, 2, 3, 4), slots(target(RecipeTransfer.Station.INVENTORY_GRID, CRAFTING, square)));
		// Shaped gaps stay gaps: a 1x2 stick column, and a 3x3 ring without its centre.
		ViewerSnapshot.Recipe column = recipe(CRAFTING.id(), 1, 2, plank, plank);
		assertEquals(List.of(1, 4), slots(target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, column)));
		assertEquals(List.of(1, 3), slots(target(RecipeTransfer.Station.INVENTORY_GRID, CRAFTING, column)));
		ViewerSnapshot.Slot stone = slot(Items.ANDESITE);
		ViewerSnapshot.Recipe ring = recipe(CRAFTING.id(), 3, 3, stone, stone, stone, stone, ViewerSnapshot.Slot.EMPTY,
				stone, stone, stone, stone);
		RecipeTransfer.Target furnace = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, ring);
		assertEquals(List.of(1, 2, 3, 4, 6, 7, 8, 9), slots(furnace));
		assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9), furnace.clear());
		assertNull(target(RecipeTransfer.Station.INVENTORY_GRID, CRAFTING, ring), "3x3 recipes do not fit the 2x2 grid");
	}

	@Test
	void shapelessRecipesFillTheGridInOrder() {
		ViewerSnapshot.Recipe three = recipe(CRAFTING.id(), 0, 0, slot(Items.CLAY_BALL), slot(Items.GOLD_INGOT),
				slot(Items.BONE));
		assertEquals(List.of(1, 2, 3), slots(target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, three)));
		assertEquals(List.of(1, 2, 3), slots(target(RecipeTransfer.Station.INVENTORY_GRID, CRAFTING, three)));
		ViewerSnapshot.Slot dirt = slot(Items.GRAVEL);
		ViewerSnapshot.Recipe five = recipe(CRAFTING.id(), 0, 0, dirt, dirt, dirt, dirt, dirt);
		assertEquals(List.of(1, 2, 3, 4, 5), slots(target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, five)));
		assertNull(target(RecipeTransfer.Station.INVENTORY_GRID, CRAFTING, five));
	}

	@Test
	void inventedCraftingRecipesUseTheSameGridsAndKeepToolsOnce() {
		ViewerSnapshot.Slot tool = new ViewerSnapshot.Slot("", List.of(new ItemStack(Items.SADDLE)), 1,
				ViewerSnapshot.Use.KEEP);
		ViewerSnapshot.Recipe invented = recipe(AI_CRAFTING.id(), 2, 1, slot(Items.FEATHER), tool);
		RecipeTransfer.Target grid = target(RecipeTransfer.Station.INVENTORY_GRID, AI_CRAFTING, invented);
		assertEquals(List.of(1, 2), slots(grid));
		assertFalse(grid.placements().get(0).single());
		assertTrue(grid.placements().get(1).single(), "a kept tool is placed once for any number of crafts");
	}

	@Test
	void stationsTakeOnlyTheirOwnCategories() {
		ViewerSnapshot.Category smelting = category(ViewerSnapshotBuilder.SMELTING, ViewerSnapshot.Layout.COOKING);
		ViewerSnapshot.Category aiSmelting = category(ViewerSnapshotBuilder.AI_SMELTING, ViewerSnapshot.Layout.COOKING);
		ViewerSnapshot.Category blasting = category(ViewerSnapshotBuilder.BLASTING, ViewerSnapshot.Layout.COOKING);
		ViewerSnapshot.Category aiBlasting = category(ViewerSnapshotBuilder.AI_STATION_PREFIX + "blasting",
				ViewerSnapshot.Layout.COOKING);
		ViewerSnapshot.Recipe ore = recipe(smelting.id(), 0, 0, slot(Items.RAW_GOLD));
		assertEquals(List.of(0), slots(target(RecipeTransfer.Station.FURNACE, smelting, ore)));
		assertEquals(List.of(0), target(RecipeTransfer.Station.FURNACE, smelting, ore).clear(), "fuel stays put");
		assertNotNull(target(RecipeTransfer.Station.FURNACE, aiSmelting, recipe(aiSmelting.id(), 0, 0, slot(Items.FEATHER))));
		assertNull(target(RecipeTransfer.Station.FURNACE, blasting, recipe(blasting.id(), 0, 0, slot(Items.RAW_GOLD))));
		assertNotNull(target(RecipeTransfer.Station.BLAST_FURNACE, aiBlasting,
				recipe(aiBlasting.id(), 0, 0, slot(Items.RAW_GOLD))));
		assertNull(target(RecipeTransfer.Station.CRAFTING_TABLE, smelting, ore));
		assertNull(target(RecipeTransfer.Station.FURNACE, CRAFTING, recipe(CRAFTING.id(), 0, 0, slot(Items.GRAVEL))));
		// A recipe filed under another category than the one given is refused.
		assertNull(target(RecipeTransfer.Station.FURNACE, smelting, recipe(aiSmelting.id(), 0, 0, slot(Items.FEATHER))));

		ViewerSnapshot.Category smithing = category(ViewerSnapshotBuilder.SMITHING, ViewerSnapshot.Layout.SMITHING);
		assertEquals(List.of(0, 1, 2), slots(target(RecipeTransfer.Station.SMITHING_TABLE, smithing,
				recipe(smithing.id(), 0, 0, slot(Items.FEATHER), slot(Items.SADDLE), slot(Items.GOLD_INGOT)))));
		ViewerSnapshot.Category loom = category(ViewerSnapshotBuilder.AI_STATION_PREFIX + "loom", ViewerSnapshot.Layout.SMITHING);
		assertEquals(List.of(0, 2), slots(target(RecipeTransfer.Station.LOOM, loom,
				recipe(loom.id(), 0, 0, slot(Items.FEATHER), ViewerSnapshot.Slot.EMPTY, slot(Items.BONE)))));
		ViewerSnapshot.Category campfire = category(ViewerSnapshotBuilder.CAMPFIRE, ViewerSnapshot.Layout.COOKING);
		for (RecipeTransfer.Station station : RecipeTransfer.Station.values()) {
			assertNull(target(station, campfire, recipe(campfire.id(), 0, 0, slot(Items.RAW_GOLD))));
		}
	}

	@Test
	void brewingPutsTheReagentOnTopAndAddsBottlesPerCraft() {
		ViewerSnapshot.Category brewing = category(ViewerSnapshotBuilder.BREWING, ViewerSnapshot.Layout.BREWING);
		ViewerSnapshot.Recipe awkward = recipe(brewing.id(), 0, 0, slot(Items.SUGAR), slot(Items.HONEY_BOTTLE),
				new ViewerSnapshot.Slot(StationRecipeExport.BREWING_FUEL_SLOT, List.of(new ItemStack(Items.GLOWSTONE_DUST)), 1,
						ViewerSnapshot.Use.DEFAULT));
		RecipeTransfer.Target target = target(RecipeTransfer.Station.BREWING_STAND, brewing, awkward);
		assertEquals(List.of(3, 0, 1, 2), slots(target));
		assertEquals(List.of(0, 1, 2, 3), target.clear(), "the fuel slot is never touched");
		assertEquals(3, target.maxCrafts());
	}

	@Test
	void workstationRecipesFollowSlotIdsOfTheOpenWorkstationOnly() {
		List<DynamicWorkstationSlot> slots = List.of(
				new DynamicWorkstationSlot("fuel", DynamicWorkstationSlotRole.FUEL, 0, 0, 64, null, null),
				new DynamicWorkstationSlot("left", DynamicWorkstationSlotRole.INPUT, 0, 0, 64, null, null),
				new DynamicWorkstationSlot("right", DynamicWorkstationSlotRole.INPUT, 0, 0, 64, null, null),
				new DynamicWorkstationSlot("out", DynamicWorkstationSlotRole.OUTPUT, 0, 0, 64, null, null));
		ViewerSnapshot.Category press = new ViewerSnapshot.Category(ViewerSnapshotBuilder.WORKSTATION_PREFIX + "press",
				"Press", ViewerSnapshot.Layout.WORKSTATION, ItemStack.EMPTY, List.of(), "press");
		ViewerSnapshot.Recipe recipe = new ViewerSnapshot.Recipe("little_chemistry:workstation/press/1", press.id(), 0, 0,
				List.of(new ViewerSnapshot.Slot("right", List.of(new ItemStack(Items.FEATHER)), 3, ViewerSnapshot.Use.CONSUME)),
				List.of(new ViewerSnapshot.Slot("out", List.of(new ItemStack(Items.BONE)), 1, ViewerSnapshot.Use.DEFAULT)),
				0, 0.0F, "");
		RecipeTransfer.Target target = RecipeTransfer.target(RecipeTransfer.Station.WORKSTATION, "press", slots, press, recipe);
		assertEquals(List.of(2), slots(target));
		assertEquals(List.of(1, 2), target.clear(), "inputs are emptied, fuel is left alone");
		assertNull(RecipeTransfer.target(RecipeTransfer.Station.WORKSTATION, "kiln", slots, press, recipe));
		assertNull(RecipeTransfer.target(RecipeTransfer.Station.CRAFTING_TABLE, null, null, press, recipe));
	}

	// ---- planning ----

	/** A plain station: stacks per menu slot, with optional per-slot capacity and refusals. */
	private static final class FakeSlots implements RecipeTransferPlan.Slots {
		final Map<Integer, ItemStack> items = new HashMap<>();
		final Map<Integer, Integer> capacity = new HashMap<>();
		final Map<Integer, Item> refuses = new HashMap<>();
		int locked = -1;

		@Override
		public ItemStack item(int slot) {
			return items.getOrDefault(slot, ItemStack.EMPTY);
		}

		@Override
		public int capacity(int slot, ItemStack stack) {
			return Math.min(capacity.getOrDefault(slot, 64), stack.getMaxStackSize());
		}

		@Override
		public boolean mayPlace(int slot, ItemStack stack) {
			return refuses.get(slot) != stack.getItem();
		}

		@Override
		public boolean mayPickup(int slot) {
			return slot != locked;
		}
	}

	private static List<ItemStack> inventory(ItemStack... stacks) {
		List<ItemStack> inventory = new ArrayList<>();
		for (int index = 0; index < RecipeTransferPlan.INVENTORY_SLOTS; index++) {
			inventory.add(index < stacks.length ? stacks[index] : ItemStack.EMPTY);
		}
		return inventory;
	}

	private static Map<Item, Integer> totals(List<ItemStack> inventory, Map<Integer, ItemStack> slots) {
		Map<Item, Integer> totals = new HashMap<>();
		for (ItemStack stack : inventory) if (!stack.isEmpty()) totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
		for (ItemStack stack : slots.values()) if (!stack.isEmpty()) totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
		return totals;
	}


	@Test
	void oneCraftMovesOneSetAndKeepsTotals() {
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		List<ItemStack> inventory = inventory(new ItemStack(Items.GRAVEL, 5), new ItemStack(Items.ACACIA_PLANKS, 10));
		FakeSlots station = new FakeSlots();
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, STICKS, inventory, station, false);
		assertTrue(plan.complete());
		assertEquals(1, plan.crafts());
		assertEquals(1, plan.slots().get(1).getCount());
		assertEquals(1, plan.slots().get(4).getCount());
		assertTrue(plan.slots().get(5).isEmpty());
		assertEquals(totals(inventory, station.items), totals(plan.inventory(), plan.slots()));
		assertEquals(10, inventory.get(1).getCount(), "the caller's inventory is never modified");
	}

	@Test
	void maxFillsUpToStackLimits() {
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		List<ItemStack> inventory = inventory(new ItemStack(Items.ACACIA_PLANKS, 64), new ItemStack(Items.ACACIA_PLANKS, 64),
				new ItemStack(Items.ACACIA_PLANKS, 7));
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, STICKS, inventory, new FakeSlots(), true);
		assertTrue(plan.complete());
		assertEquals(64, plan.crafts());
		assertEquals(64, plan.slots().get(1).getCount());
		assertEquals(64, plan.slots().get(4).getCount());
		assertEquals(7, totals(plan.inventory(), Map.of()).get(Items.ACACIA_PLANKS));

		List<ItemStack> few = inventory(new ItemStack(Items.ACACIA_PLANKS, 9));
		RecipeTransferPlan odd = RecipeTransferPlan.plan(target, STICKS, few, new FakeSlots(), true);
		assertEquals(4, odd.crafts());
		assertEquals(1, totals(odd.inventory(), Map.of()).get(Items.ACACIA_PLANKS));
	}

	@Test
	void whatIsInTheStationGoesBackFirstAndCountsAsAvailable() {
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		FakeSlots station = new FakeSlots();
		station.items.put(9, new ItemStack(Items.ACACIA_PLANKS, 1));
		station.items.put(5, new ItemStack(Items.GRAVEL, 3));
		List<ItemStack> inventory = inventory(new ItemStack(Items.ACACIA_PLANKS, 1));
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, STICKS, inventory, station, false);
		assertTrue(plan.complete());
		assertTrue(plan.slots().get(5).isEmpty(), "stray items are cleared out of the grid");
		assertTrue(plan.slots().get(9).isEmpty());
		assertEquals(Items.ACACIA_PLANKS, plan.slots().get(1).getItem());
		assertEquals(Items.ACACIA_PLANKS, plan.slots().get(4).getItem());
		assertEquals(3, totals(plan.inventory(), Map.of()).get(Items.GRAVEL));
		assertEquals(totals(inventory, station.items), totals(plan.inventory(), plan.slots()));
	}

	@Test
	void missingInputsAreReportedAndNothingIsPlanned() {
		ViewerSnapshot.Recipe recipe = recipe(ViewerSnapshotBuilder.CRAFTING, 3, 1, slot(Items.ACACIA_PLANKS),
				slot(Items.GOLD_INGOT), slot(Items.ACACIA_PLANKS));
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, recipe);
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, recipe,
				inventory(new ItemStack(Items.ACACIA_PLANKS, 1)), new FakeSlots(), true);
		assertEquals(RecipeTransferPlan.Problem.MISSING, plan.problem());
		assertEquals(List.of(1, 2), plan.missing(), "one plank covers the first slot; the ingot and second plank are missing");
		assertTrue(plan.slots().isEmpty());
	}

	@Test
	void alternativesMatchAnyListedStackButPlaceOneKind() {
		ViewerSnapshot.Slot planks = ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.ACACIA_PLANKS),
				new ItemStack(Items.JUNGLE_PLANKS)));
		ViewerSnapshot.Recipe recipe = recipe(ViewerSnapshotBuilder.CRAFTING, 1, 2, planks, planks);
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, recipe);
		List<ItemStack> inventory = inventory(new ItemStack(Items.ACACIA_PLANKS, 3), new ItemStack(Items.JUNGLE_PLANKS, 5));
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, recipe, inventory, new FakeSlots(), true);
		assertTrue(plan.complete());
		// Each grid slot holds one kind, so 3 oak + 5 birch give 3 crafts, not 4.
		assertEquals(3, plan.crafts());
		assertEquals(Items.JUNGLE_PLANKS, plan.slots().get(1).getItem(), "the most plentiful kind goes first");
		assertEquals(3, plan.slots().get(1).getCount());
		assertEquals(Items.ACACIA_PLANKS, plan.slots().get(4).getItem());
		assertEquals(totals(inventory, Map.of()), totals(plan.inventory(), plan.slots()));
	}

	@Test
	void ingredientIdentityFollowsLittleChemistryRules() {
		ItemStack recorded = new ItemStack(Items.FEATHER);
		recorded.set(DynamicContentObjects.CONTENT_ID, Identifier.fromNamespaceAndPath("little_chemistry", "scroll"));
		ItemStack worn = recorded.copy();
		CompoundTag tag = new CompoundTag();
		tag.putInt("charge", 2);
		worn.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		ViewerSnapshot.Slot scroll = ViewerSnapshot.Slot.of(List.of(recorded));
		assertTrue(RecipeTransferPlan.matches(scroll, worn), "an invented item matches by content");
		assertFalse(RecipeTransferPlan.matches(scroll, new ItemStack(Items.FEATHER)), "plain paper is not the scroll");
		ItemStack taggedStick = new ItemStack(Items.BONE);
		taggedStick.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		assertFalse(RecipeTransferPlan.matches(slot(Items.BONE), taggedStick), "vanilla items match exactly");

		ViewerSnapshot.Recipe recipe = recipe(ViewerSnapshotBuilder.AI_CRAFTING, 1, 1, scroll);
		RecipeTransfer.Target target = target(RecipeTransfer.Station.INVENTORY_GRID, AI_CRAFTING, recipe);
		RecipeTransferPlan plan = RecipeTransferPlan.plan(target, recipe,
				inventory(new ItemStack(Items.FEATHER, 4), worn.copyWithCount(2)), new FakeSlots(), true);
		assertTrue(plan.complete());
		assertEquals(2, plan.slots().get(1).getCount());
		assertTrue(ItemStack.isSameItemSameComponents(worn, plan.slots().get(1)), "the player's own stack is moved as is");
	}

	@Test
	void fullInventoryOrLockedStationBlocksTheTransfer() {
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		ItemStack[] full = new ItemStack[RecipeTransferPlan.INVENTORY_SLOTS];
		for (int index = 0; index < full.length; index++) full[index] = new ItemStack(Items.ANDESITE, 64);
		full[0] = new ItemStack(Items.ACACIA_PLANKS, 64);
		FakeSlots station = new FakeSlots();
		station.items.put(7, new ItemStack(Items.GRAVEL, 1));
		assertEquals(RecipeTransferPlan.Problem.INVENTORY_FULL,
				RecipeTransferPlan.plan(target, STICKS, inventory(full), station, false).problem());

		FakeSlots locked = new FakeSlots();
		locked.items.put(1, new ItemStack(Items.ACACIA_PLANKS, 1));
		locked.locked = 1;
		assertEquals(RecipeTransferPlan.Problem.LOCKED,
				RecipeTransferPlan.plan(target, STICKS, inventory(new ItemStack(Items.ACACIA_PLANKS, 4)), locked, false).problem());
	}

	@Test
	void slotRulesAndCapacitiesAreRespected() {
		ViewerSnapshot.Category brewing = category(ViewerSnapshotBuilder.BREWING, ViewerSnapshot.Layout.BREWING);
		ViewerSnapshot.Recipe awkward = recipe(brewing.id(), 0, 0, slot(Items.SUGAR), slot(Items.HONEY_BOTTLE));
		RecipeTransfer.Target target = target(RecipeTransfer.Station.BREWING_STAND, brewing, awkward);
		FakeSlots stand = new FakeSlots();
		for (int bottle = 0; bottle < 3; bottle++) stand.capacity.put(bottle, 1);
		stand.items.put(4, new ItemStack(Items.GLOWSTONE_DUST, 2));
		List<ItemStack> inventory = inventory(new ItemStack(Items.SUGAR, 5), new ItemStack(Items.HONEY_BOTTLE, 8));
		RecipeTransferPlan max = RecipeTransferPlan.plan(target, awkward, inventory, stand, true);
		assertTrue(max.complete());
		assertEquals(3, max.crafts());
		assertEquals(1, max.slots().get(3).getCount(), "one reagent brews all three bottles");
		for (int bottle = 0; bottle < 3; bottle++) assertEquals(1, max.slots().get(bottle).getCount());
		assertFalse(max.slots().containsKey(4), "fuel is left alone");
		RecipeTransferPlan one = RecipeTransferPlan.plan(target, awkward, inventory, stand, false);
		assertEquals(1, one.slots().get(0).getCount());
		assertTrue(one.slots().get(1).isEmpty());

		FakeSlots picky = new FakeSlots();
		picky.refuses.put(3, Items.SUGAR);
		RecipeTransferPlan refused = RecipeTransferPlan.plan(target, awkward, inventory, picky, false);
		assertEquals(List.of(0), refused.missing(), "a slot that refuses the item counts as missing");

		ViewerSnapshot.Slot tool = new ViewerSnapshot.Slot("", List.of(new ItemStack(Items.SADDLE)), 1, ViewerSnapshot.Use.KEEP);
		ViewerSnapshot.Recipe trim = recipe(ViewerSnapshotBuilder.AI_CRAFTING, 2, 1, slot(Items.FEATHER), tool);
		RecipeTransferPlan trimmed = RecipeTransferPlan.plan(target(RecipeTransfer.Station.CRAFTING_TABLE, AI_CRAFTING, trim),
				trim, inventory(new ItemStack(Items.FEATHER, 20), new ItemStack(Items.SADDLE)), new FakeSlots(), true);
		assertEquals(20, trimmed.crafts());
		assertEquals(1, trimmed.slots().get(2).getCount(), "the kept tool goes in once");

		ViewerSnapshot.Slot oneOnly = slot(Items.SADDLE);
		ViewerSnapshot.Recipe consume = recipe(ViewerSnapshotBuilder.CRAFTING, 2, 1, slot(Items.FEATHER), oneOnly);
		RecipeTransferPlan capped = RecipeTransferPlan.plan(target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, consume),
				consume, inventory(new ItemStack(Items.FEATHER, 20), new ItemStack(Items.SADDLE), new ItemStack(Items.SADDLE)),
				new FakeSlots(), true);
		assertEquals(1, capped.crafts(), "a stack-of-one ingredient caps the crafts at one");
	}

	// ---- applying through a menu ----

	/** A station menu over plain containers; {@code refuseSlot} drops whatever is set into it, like a locked table. */
	private static final class TestMenu extends AbstractContainerMenu {
		TestMenu(Container station) {
			super(null, 7);
			for (int index = 0; index < station.getContainerSize(); index++) addSlot(new Slot(station, index, 0, 0));
		}

		@Override
		public ItemStack quickMoveStack(Player player, int slot) {
			return ItemStack.EMPTY;
		}

		@Override
		public boolean stillValid(Player player) {
			return true;
		}
	}

	private static final class RefusingContainer extends SimpleContainer {
		private final int refuseSlot;

		RefusingContainer(int size, int refuseSlot) {
			super(size);
			this.refuseSlot = refuseSlot;
		}

		@Override
		public void setItem(int slot, ItemStack stack) {
			if (slot == refuseSlot && !stack.isEmpty()) return;
			super.setItem(slot, stack);
		}
	}

	private static Map<Item, Integer> totals(Container... containers) {
		Map<Item, Integer> totals = new HashMap<>();
		for (Container container : containers) {
			for (int index = 0; index < container.getContainerSize(); index++) {
				ItemStack stack = container.getItem(index);
				if (!stack.isEmpty()) totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		return totals;
	}

	@Test
	void applyMovesItemsThroughTheMenuSlots() {
		SimpleContainer grid = new SimpleContainer(10);
		grid.setItem(3, new ItemStack(Items.GRAVEL, 2));
		SimpleContainer inventory = new SimpleContainer(RecipeTransferPlan.INVENTORY_SLOTS);
		inventory.setItem(0, new ItemStack(Items.ACACIA_PLANKS, 40));
		inventory.setItem(20, new ItemStack(Items.ACACIA_PLANKS, 30));
		Map<Item, Integer> before = totals(grid, inventory);
		TestMenu menu = new TestMenu(grid);
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		assertTrue(RecipeTransferServer.apply(menu, inventory, null, target, STICKS, true));
		assertEquals(35, grid.getItem(1).getCount());
		assertEquals(35, grid.getItem(4).getCount());
		assertTrue(grid.getItem(3).isEmpty());
		assertEquals(before, totals(grid, inventory));
		assertEquals(0, totals(inventory).getOrDefault(Items.ACACIA_PLANKS, 0));
		assertEquals(2, totals(inventory).get(Items.GRAVEL));

		assertTrue(RecipeTransferServer.apply(menu, inventory, null, target, STICKS, false));
		assertEquals(1, grid.getItem(1).getCount(), "a single transfer first returns the grid, then places one set");
		assertEquals(before, totals(grid, inventory));
	}

	@Test
	void applyChangesNothingWhenItCannotComplete() {
		SimpleContainer grid = new SimpleContainer(10);
		grid.setItem(2, new ItemStack(Items.GRAVEL, 1));
		SimpleContainer inventory = new SimpleContainer(RecipeTransferPlan.INVENTORY_SLOTS);
		inventory.setItem(5, new ItemStack(Items.ACACIA_PLANKS, 1));
		TestMenu menu = new TestMenu(grid);
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		assertFalse(RecipeTransferServer.apply(menu, inventory, null, target, STICKS, false));
		assertEquals(1, grid.getItem(2).getCount());
		assertEquals(1, inventory.getItem(5).getCount());
	}

	@Test
	void applyRollsBackWhenASlotRefusesMidway() {
		RefusingContainer grid = new RefusingContainer(10, 4);
		grid.setItem(2, new ItemStack(Items.GRAVEL, 1));
		SimpleContainer inventory = new SimpleContainer(RecipeTransferPlan.INVENTORY_SLOTS);
		inventory.setItem(5, new ItemStack(Items.ACACIA_PLANKS, 6));
		Map<Item, Integer> before = totals(grid, inventory);
		TestMenu menu = new TestMenu(grid);
		RecipeTransfer.Target target = target(RecipeTransfer.Station.CRAFTING_TABLE, CRAFTING, STICKS);
		assertFalse(RecipeTransferServer.apply(menu, inventory, null, target, STICKS, true));
		assertEquals(before, totals(grid, inventory));
		assertEquals(1, grid.getItem(2).getCount());
		assertEquals(6, inventory.getItem(5).getCount());
	}
}
