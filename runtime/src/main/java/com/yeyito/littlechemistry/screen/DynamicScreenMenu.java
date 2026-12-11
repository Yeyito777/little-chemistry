package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** One menu type for every generated screen: host slots, optional player inventory, and live widget values. */
public final class DynamicScreenMenu extends AbstractContainerMenu implements WidgetMenu {
	public static MenuType<DynamicScreenMenu> TYPE;

	private final DynamicScreen screen;
	private final ScreenOpenData openData;
	private final ScreenHost host;
	private final Player player;
	private final Container container;
	private final int hostSlots;
	private final WidgetSync sync;

	public static void register() {
		TYPE = Registry.register(BuiltInRegistries.MENU, Engine.id("dynamic_screen"),
				new ExtendedMenuType<>(DynamicScreenMenu::new, ScreenOpenData.STREAM_CODEC));
	}

	/** Client. */
	public DynamicScreenMenu(int containerId, Inventory inventory, ScreenOpenData data) {
		this(containerId, inventory, data, clientScreen(data), null,
				data.containerSize() > 0 ? new SimpleContainer(data.containerSize()) : null);
	}

	/** Server. */
	DynamicScreenMenu(int containerId, Inventory inventory, ScreenOpenData data, DynamicScreen screen, ScreenHost host) {
		this(containerId, inventory, data, screen, host, host.container());
	}

	private DynamicScreenMenu(int containerId, Inventory inventory, ScreenOpenData data, DynamicScreen screen,
			ScreenHost host, Container container) {
		super(TYPE, containerId);
		this.screen = screen;
		this.openData = data;
		this.host = host;
		this.player = inventory.player;
		this.container = container;
		this.sync = new WidgetSync(screen.bindings());
		int added = 0;
		if (container != null) {
			for (DynamicWidget widget : screen.widgets()) {
				if (widget.kind() != DynamicWidget.Kind.SLOT || widget.slot() >= container.getContainerSize()) continue;
				addSlot(new HostSlot(container, widget.slot(), widget.x() + 1, widget.y() + 1, widget.tab()));
				added++;
			}
			if (added > 0) container.startOpen(player);
		}
		this.hostSlots = added;
		if (screen.showsPlayerInventory()) {
			addStandardInventorySlots(inventory, screen.playerInventoryX() + 1, screen.playerInventoryY() + 1);
		}
	}

	private static DynamicScreen clientScreen(ScreenOpenData data) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(data.content());
		DynamicScreen screen = definition == null || definition.screens() == null ? null
				: definition.screens().screen(data.screen());
		return screen != null ? screen : DynamicScreen.of(data.screen(), "", 176, 60);
	}

	public DynamicScreen screen() {
		return screen;
	}

	public ScreenOpenData openData() {
		return openData;
	}

	@Override
	public List<DynamicWidget> widgets() {
		return screen.widgets();
	}

	@Override
	public int backdrop() {
		return screen.background();
	}

	@Override
	public WidgetSync widgetSync() {
		return sync;
	}

	@Override
	public DynamicContentDefinition widgetOwner() {
		return host != null ? host.definition() : DynamicContentCatalog.find(openData.content());
	}

	@Override
	public void widgetAction(ServerPlayer actor, int index, double number, String text) {
		if (host == null || actor != player) return;
		WidgetActions.apply(screen.widgets(), index, number, text, host, actor, screen.id());
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (host != null && player instanceof ServerPlayer serverPlayer) {
			sync.serverTick(serverPlayer, containerId, ScreenValues.server(host, serverPlayer));
		}
	}

	@Override
	public boolean stillValid(Player viewer) {
		if (host == null) return true;
		if (!host.stillValid(viewer)) return false;
		DynamicContentDefinition current = DynamicContentCatalog.find(host.definition().name());
		// Re-invented or deleted content closes its open screens; reopening shows the new layout.
		return current != null && current.screens() != null && screen.equals(current.screens().screen(screen.id()));
	}

	@Override
	public ItemStack quickMoveStack(Player mover, int slotIndex) {
		if (slotIndex < 0 || slotIndex >= slots.size()) return ItemStack.EMPTY;
		Slot source = slots.get(slotIndex);
		if (!source.hasItem() || !source.mayPickup(mover)) return ItemStack.EMPTY;
		ItemStack stack = source.getItem();
		ItemStack original = stack.copy();
		if (slotIndex < hostSlots) {
			if (!moveItemStackTo(stack, hostSlots, slots.size(), true)) return ItemStack.EMPTY;
		} else {
			boolean moved = false;
			for (int index = 0; index < hostSlots && !stack.isEmpty(); index++) {
				Slot target = slots.get(index);
				if (!target.mayPlace(stack)) continue;
				moved |= moveItemStackTo(stack, index, index + 1, false);
			}
			if (!moved) return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) source.setByPlayer(ItemStack.EMPTY);
		else source.setChanged();
		return original;
	}

	@Override
	public void removed(Player viewer) {
		super.removed(viewer);
		if (container != null && hostSlots > 0) container.stopOpen(viewer);
		if (host != null && viewer instanceof ServerPlayer serverPlayer) {
			WidgetActions.releaseHeld(screen.widgets(), host, serverPlayer, screen.id());
			WidgetActions.event(host, serverPlayer, screen.id(), "", "close", 0, "");
		}
	}

	/** A slot of the host's inventory that keeps the host's own placement rules and hides with its tab. */
	public static final class HostSlot extends Slot {
		private final String tab;
		public String activeTab;

		HostSlot(Container container, int index, int x, int y, String tab) {
			super(container, index, x, y);
			this.tab = tab;
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return container.canPlaceItem(getContainerSlot(), stack);
		}

		@Override
		public boolean isActive() {
			return tab == null || activeTab == null || tab.equals(activeTab);
		}

		public String tab() {
			return tab;
		}
	}
}
