package com.yeyito.littlechemistry.crafting;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Synchronizes a station menu's Make Recipe state and holds the slot rewiring shared by every station mixin. */
public final class StationMenuState extends DataSlot {
	private final StationMenuAccess menu;
	private final Level level;
	private int clientState;

	public StationMenuState(StationMenuAccess menu, Level level) {
		this.menu = menu;
		this.level = level;
	}

	/** The recipe book when this is the server's menu; null on the client. */
	public StationRecipes recipes() {
		AiCraftingManager manager = AiCraftingManager.active();
		return manager != null && manager.belongsTo(level) ? manager.stations() : null;
	}

	/** The invented result for the menu's current inputs; empty on the client or when unknown. */
	public ItemStack find() {
		StationRecipes recipes = recipes();
		return recipes == null ? ItemStack.EMPTY
				: recipes.find(menu.littleChemistry$station(), menu.littleChemistry$stationInputs());
	}

	@Override
	public int get() {
		StationRecipes recipes = recipes();
		return recipes == null ? clientState : recipes.state(menu);
	}

	@Override
	public void set(int value) {
		clientState = value;
	}

	/** Lets the named input slots take any item placed by hand, keeping vanilla's shift-click routing. */
	public static void openInputs(AbstractContainerMenu menu, int... indices) {
		for (int index : indices) menu.slots.set(index, new StationInputSlot(menu, menu.slots.get(index)));
	}

	public static void wrapResult(AbstractContainerMenu menu, int resultIndex, int... inputIndices) {
		menu.slots.set(resultIndex, new StationResultSlot(menu, menu.slots.get(resultIndex), inputIndices));
	}

	/** Clients recompute vanilla results themselves and clear an invented one, so force it to be sent again. */
	public static void resendResult(AbstractContainerMenu menu, int resultIndex) {
		menu.setRemoteSlot(resultIndex, ItemStack.EMPTY);
	}

	public static ItemStack item(AbstractContainerMenu menu, int index) {
		Slot slot = menu.slots.get(index);
		return slot.getItem();
	}
}
