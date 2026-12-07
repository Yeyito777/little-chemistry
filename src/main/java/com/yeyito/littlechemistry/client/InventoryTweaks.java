package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.inventory.InventorySorting;
import com.yeyito.littlechemistry.gameplay.mixin.AbstractContainerScreenAccessor;
import com.yeyito.littlechemistry.network.SortInventoryPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Mouse Tweaks-style inventory handling plus sort buttons. Every tweak is a sequence of ordinary container clicks, so
 * it behaves exactly like doing the same clicks by hand and works on any server:
 * <ul>
 * <li>Right-drag with an item: one item into each slot the cursor enters.</li>
 * <li>Left-drag with an item over stacks of the same item: gathers them onto the cursor (shift: moves them).</li>
 * <li>Shift + left-drag with an empty cursor: shift-clicks every slot the cursor enters.</li>
 * <li>Wheel over a stack: down moves one item to the other inventory, up pulls one matching item from it.</li>
 * </ul>
 * Each tweak stands down when another installed mod already does it (see {@link OtherMouseMods}); the sort buttons
 * stay.
 */
final class InventoryTweaks {
	private static final int LEFT = 1;
	private static final int RIGHT = 3;
	private static final Component SORT = Component.translatable("button.little_chemistry.sort");
	private static final WidgetSprites SORT_SPRITES = new WidgetSprites(LittleChemistry.id("sort"),
			LittleChemistry.id("sort"), LittleChemistry.id("sort_highlighted"));

	private enum Drag { NONE, PLACE_ONE, SHIFT_MOVE, LEFT_ARMED, GATHER }

	private static Drag drag = Drag.NONE;
	private static Slot pressed;
	private static final Set<Slot> visited = new HashSet<>();

	private InventoryTweaks() {
	}

	static void register() {
		String dragOwner = OtherMouseMods.dragOwner(FabricLoader.getInstance()::isModLoaded).orElse(null);
		String wheelOwner = OtherMouseMods.wheelOwner(FabricLoader.getInstance()::isModLoaded).orElse(null);
		if (dragOwner != null) {
			LittleChemistry.LOGGER.info("{} is installed; Little Chemistry's inventory drag tweaks are off", dragOwner);
		}
		if (wheelOwner != null) {
			LittleChemistry.LOGGER.info("{} is installed; Little Chemistry's inventory wheel tweak is off", wheelOwner);
		}
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container)
					|| screen instanceof CreativeModeInventoryScreen) return;
			reset();
			addSortButtons(container);
			if (dragOwner == null) {
				ScreenMouseEvents.allowMouseClick(screen).register((current, event) -> mouseClicked(container, event));
				ScreenMouseEvents.allowMouseDrag(screen).register((current, event, dx, dy) ->
						mouseDragged(container, event));
				ScreenMouseEvents.allowMouseRelease(screen).register((current, event) -> mouseReleased());
			}
			if (wheelOwner == null) {
				ScreenMouseEvents.allowMouseScroll(screen).register((current, x, y, scrollX, scrollY) ->
						mouseScrolled(container, x, y, scrollY));
			}
			ScreenEvents.remove(screen).register(removed -> reset());
		});
	}

	private static void reset() {
		drag = Drag.NONE;
		pressed = null;
		visited.clear();
	}

	// Sort buttons -----------------------------------------------------------------------------------------------

	private static void addSortButtons(AbstractContainerScreen<?> screen) {
		if (!ClientPlayNetworking.canSend(SortInventoryPayload.TYPE)) return;
		AbstractContainerMenu menu = screen.getMenu();
		Set<Container> seen = new LinkedHashSet<>();
		for (Slot anchor : menu.slots) {
			List<Slot> section = InventorySorting.section(menu, anchor);
			if (section.isEmpty() || !seen.add(anchor.container)) continue;
			int slotIndex = section.getFirst().index;
			ImageButton button = new ImageButton(9, 9, SORT_SPRITES, pressedButton -> {
				ClientPlayNetworking.send(new SortInventoryPayload(menu.containerId, slotIndex));
				screen.setFocused(null); // otherwise the button keeps its highlighted look after the click
			}, SORT);
			button.setTooltip(Tooltip.create(SORT));
			place(screen, section, button);
			Screens.getWidgets(screen).add(button);
			ScreenEvents.beforeExtract(screen).register((shown, graphics, mouseX, mouseY, delta) ->
					place(screen, section, button));
		}
	}

	/** Top-right corner of the section, in the label row just above its first slots. */
	private static void place(AbstractContainerScreen<?> screen, List<Slot> section, ImageButton button) {
		AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor) screen;
		int right = Integer.MIN_VALUE;
		int top = Integer.MAX_VALUE;
		for (Slot slot : section) {
			right = Math.max(right, slot.x);
			top = Math.min(top, slot.y);
		}
		button.setPosition(bounds.littleChemistry$leftPos() + right + 8, bounds.littleChemistry$topPos() + top - 11);
	}

	// Drags ------------------------------------------------------------------------------------------------------

	private static boolean mouseClicked(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		reset();
		Slot slot = slotAt(screen, event.x(), event.y());
		if (slot == null) return true;
		ItemStack carried = screen.getMenu().getCarried();
		if (event.button() == RIGHT && !carried.isEmpty() && !event.hasShiftDown()) {
			click(screen, slot, 1, ContainerInput.PICKUP);
			drag = Drag.PLACE_ONE;
		} else if (event.button() == LEFT && carried.isEmpty() && event.hasShiftDown()) {
			drag = Drag.SHIFT_MOVE; // vanilla shift-clicks the pressed slot (and keeps its double-click move-all)
		} else if (event.button() == LEFT && !carried.isEmpty()) {
			drag = Drag.LEFT_ARMED; // vanilla's even-split drag unless the drag reaches a matching stack first
		} else {
			return true;
		}
		pressed = slot;
		visited.add(slot);
		return drag != Drag.PLACE_ONE;
	}

	private static boolean mouseDragged(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
		if (drag == Drag.NONE) return true;
		Slot slot = slotAt(screen, event.x(), event.y());
		AbstractContainerMenu menu = screen.getMenu();
		ItemStack carried = menu.getCarried();
		switch (drag) {
			case PLACE_ONE -> {
				if (slot != null && visited.add(slot) && !carried.isEmpty() && acceptsOne(slot, carried)) {
					click(screen, slot, 1, ContainerInput.PICKUP);
				}
				return false;
			}
			case SHIFT_MOVE -> {
				if (slot != null && visited.add(slot) && slot.hasItem() && carried.isEmpty()) {
					click(screen, slot, 0, ContainerInput.QUICK_MOVE);
				}
				return true;
			}
			case LEFT_ARMED -> {
				if (slot == null || visited.contains(slot) || !gatherable(slot, carried, event.hasShiftDown())) return true;
				AbstractContainerScreenAccessor state = (AbstractContainerScreenAccessor) screen;
				Set<Slot> split = state.littleChemistry$quickCraftSlots();
				if (split.stream().anyMatch(other -> other != pressed)) return true; // already splitting
				state.littleChemistry$setQuickCrafting(false);
				split.clear();
				drag = Drag.GATHER;
				visited.add(slot);
				gather(screen, slot, event.hasShiftDown());
				return false;
			}
			case GATHER -> {
				if (slot != null && visited.add(slot) && gatherable(slot, carried, event.hasShiftDown())) {
					gather(screen, slot, event.hasShiftDown());
				}
				return false;
			}
			default -> {
				return true;
			}
		}
	}

	private static boolean mouseReleased() {
		Drag finished = drag;
		reset();
		// Our drags already did their clicks; vanilla's release would place or swap the cursor again.
		return finished != Drag.PLACE_ONE && finished != Drag.GATHER;
	}

	private static boolean acceptsOne(Slot slot, ItemStack carried) {
		if (!slot.mayPlace(carried)) return false;
		ItemStack present = slot.getItem();
		return present.isEmpty() || ItemStack.isSameItemSameComponents(present, carried)
				&& present.getCount() < slot.getMaxStackSize(present);
	}

	private static boolean gatherable(Slot slot, ItemStack carried, boolean shift) {
		if (carried.isEmpty() || !slot.hasItem() || !ItemStack.isSameItemSameComponents(slot.getItem(), carried)) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !slot.mayPickup(minecraft.player)) return false;
		return shift || slot.mayPlace(carried) && carried.getCount() < carried.getMaxStackSize();
	}

	/** Shift: moves the stack to the other inventory. Otherwise: drop the cursor onto it and pick it all back up. */
	private static void gather(AbstractContainerScreen<?> screen, Slot slot, boolean shift) {
		if (shift) {
			click(screen, slot, 0, ContainerInput.QUICK_MOVE);
			return;
		}
		click(screen, slot, 0, ContainerInput.PICKUP);
		click(screen, slot, 0, ContainerInput.PICKUP);
	}

	// Wheel ------------------------------------------------------------------------------------------------------

	private static boolean mouseScrolled(AbstractContainerScreen<?> screen, double x, double y, double scrollY) {
		if (scrollY == 0 || drag != Drag.NONE) return true;
		Slot slot = slotAt(screen, x, y);
		AbstractContainerMenu menu = screen.getMenu();
		if (slot == null || !slot.hasItem() || !menu.getCarried().isEmpty()
				|| slot.getItem().getItem() instanceof BundleItem) return true;
		if (scrollY < 0) push(screen, slot);
		else pull(screen, slot);
		return false;
	}

	/** One item from the hovered stack into the other inventory: a matching stack with room first, then a gap. */
	private static void push(AbstractContainerScreen<?> screen, Slot slot) {
		Minecraft minecraft = Minecraft.getInstance();
		ItemStack stack = slot.getItem();
		if (minecraft.player == null || !slot.mayPickup(minecraft.player) || !slot.mayPlace(stack)) return;
		Slot target = null;
		for (Slot candidate : otherSide(screen.getMenu(), slot, stack)) {
			if (!candidate.mayPlace(stack)) continue;
			ItemStack present = candidate.getItem();
			if (present.isEmpty()) {
				if (target == null) target = candidate;
			} else if (ItemStack.isSameItemSameComponents(present, stack)
					&& present.getCount() < candidate.getMaxStackSize(present)) {
				target = candidate;
				break;
			}
		}
		if (target == null) return;
		click(screen, slot, 0, ContainerInput.PICKUP);
		click(screen, target, 1, ContainerInput.PICKUP);
		if (!screen.getMenu().getCarried().isEmpty()) click(screen, slot, 0, ContainerInput.PICKUP);
	}

	/** One matching item from the other inventory into the hovered stack, taken from the last such stack. */
	private static void pull(AbstractContainerScreen<?> screen, Slot slot) {
		Minecraft minecraft = Minecraft.getInstance();
		ItemStack stack = slot.getItem();
		if (minecraft.player == null || !slot.mayPlace(stack) || stack.getCount() >= slot.getMaxStackSize(stack)) return;
		Slot source = null;
		for (Slot candidate : otherSide(screen.getMenu(), slot, stack)) {
			ItemStack present = candidate.getItem();
			if (candidate != slot && ItemStack.isSameItemSameComponents(present, stack)
					&& candidate.mayPickup(minecraft.player) && candidate.mayPlace(present)) {
				source = candidate;
			}
		}
		if (source == null) return;
		click(screen, source, 0, ContainerInput.PICKUP);
		click(screen, slot, 1, ContainerInput.PICKUP);
		if (!screen.getMenu().getCarried().isEmpty()) click(screen, source, 0, ContainerInput.PICKUP);
	}

	/**
	 * The inventory on the other side of a slot: the player's hotbar then main inventory for a container slot; the
	 * open container's slots that take the item for a player slot; otherwise the hotbar and main inventory swap.
	 */
	private static List<Slot> otherSide(AbstractContainerMenu menu, Slot slot, ItemStack stack) {
		List<Slot> hotbar = new ArrayList<>();
		List<Slot> main = new ArrayList<>();
		List<Slot> storage = new ArrayList<>();
		for (Slot candidate : menu.slots) {
			if (candidate == slot || !candidate.isActive()) continue;
			if (candidate.container instanceof Inventory) {
				int index = candidate.getContainerSlot();
				if (index < 9) hotbar.add(candidate);
				else if (index < 36) main.add(candidate);
			} else if (!(candidate.container instanceof CraftingContainer) && candidate.mayPlace(stack)) {
				storage.add(candidate);
			}
		}
		List<Slot> result = new ArrayList<>();
		if (!(slot.container instanceof Inventory)) {
			result.addAll(hotbar);
			result.addAll(main);
		} else if (!storage.isEmpty()) {
			result.addAll(storage);
		} else if (slot.getContainerSlot() < 9) {
			result.addAll(main);
		} else if (slot.getContainerSlot() < 36) {
			result.addAll(hotbar);
		} else {
			result.addAll(main);
			result.addAll(hotbar);
		}
		return result;
	}

	// Shared -----------------------------------------------------------------------------------------------------

	private static Slot slotAt(AbstractContainerScreen<?> screen, double x, double y) {
		AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor) screen;
		double localX = x - bounds.littleChemistry$leftPos();
		double localY = y - bounds.littleChemistry$topPos();
		for (Slot slot : screen.getMenu().slots) {
			if (slot.isActive() && localX >= slot.x - 1 && localX < slot.x + 17
					&& localY >= slot.y - 1 && localY < slot.y + 17) return slot;
		}
		return null;
	}

	private static void click(AbstractContainerScreen<?> screen, Slot slot, int button, ContainerInput input) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameMode == null || minecraft.player == null) return;
		minecraft.gameMode.handleContainerInput(screen.getMenu().containerId, slot.index, button, input, minecraft.player);
	}
}
