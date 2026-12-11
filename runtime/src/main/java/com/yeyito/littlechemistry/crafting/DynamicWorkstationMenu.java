package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicWorkstationButton;
import com.yeyito.littlechemistry.content.DynamicWorkstationButtonRole;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationStateChannel;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** One fixed menu implementation for every synchronized AI-defined workstation layout. */
public final class DynamicWorkstationMenu extends AbstractContainerMenu implements AiRecipeMenuAccess,
		com.yeyito.littlechemistry.screen.WidgetMenu, com.yeyito.littlechemistry.station.StationWorkMenu {
	public static MenuType<DynamicWorkstationMenu> TYPE;

	private final DynamicWorkstationSpec specification;
	private final String workstationName;
	private final Container workstation;
	private final DynamicBlockEntity serverWorkstation;
	private final int machineSlots;
	private int clientRecipeState;
	private final int[] clientUiState;
	private final int[] clientLockWords = new int[4];
	private final Player viewer;
	private final com.yeyito.littlechemistry.screen.WidgetSync widgetSync;
	private com.yeyito.littlechemistry.station.StationWorkSlots stationWorkSlots;

	public static void register() {
		TYPE = Registry.register(BuiltInRegistries.MENU, Engine.id("dynamic_workstation"),
				new ExtendedMenuType<>(DynamicWorkstationMenu::new, WorkstationOpenData.STREAM_CODEC));
	}

	/** Client constructor used by ExtendedMenuType. */
	public DynamicWorkstationMenu(int containerId, Inventory inventory, WorkstationOpenData openingData) {
		this(containerId, inventory, new SimpleContainer(openingData.specification().slots().size()),
				openingData.specification(), null, openingData.contentId().getPath());
	}

	/** Authoritative server constructor used by DynamicBlockEntity. */
	public DynamicWorkstationMenu(int containerId, Inventory inventory, DynamicBlockEntity workstation,
			DynamicWorkstationSpec specification) {
		this(containerId, inventory, workstation, specification, workstation,
				workstation.contentId() == null ? "" : workstation.contentId().getPath());
	}

	private DynamicWorkstationMenu(int containerId, Inventory inventory, Container workstation,
			DynamicWorkstationSpec specification, DynamicBlockEntity serverWorkstation, String workstationName) {
		super(TYPE, containerId);
		this.specification = specification;
		this.workstationName = workstationName;
		this.workstation = workstation;
		this.serverWorkstation = serverWorkstation;
		this.machineSlots = specification.slots().size();
		this.clientUiState = new int[specification.ui().stateChannels().size()];
		this.viewer = inventory.player;
		java.util.LinkedHashSet<String> widgetBindings = new java.util.LinkedHashSet<>();
		for (com.yeyito.littlechemistry.screen.DynamicWidget widget : specification.ui().widgets()) {
			widgetBindings.addAll(widget.bindings());
		}
		this.widgetSync = new com.yeyito.littlechemistry.screen.WidgetSync(List.copyOf(widgetBindings));
		for (int index = 0; index < machineSlots; index++) {
			this.addSlot(new WorkstationSlot(workstation, index, specification.slots().get(index), inventory.player));
		}
		this.addStandardInventorySlots(inventory,
				specification.ui().playerInventoryX(), specification.ui().playerInventoryY());
		this.addDataSlot(new DataSlot() {
			@Override public int get() {
				return DynamicWorkstationMenu.this.serverWorkstation == null
						? clientRecipeState : DynamicWorkstationMenu.this.serverWorkstation.recipeMenuState();
			}
			@Override public void set(int value) { clientRecipeState = value; }
		});
		for (int index = 0; index < specification.ui().stateChannels().size(); index++) {
			int channelIndex = index;
			DynamicWorkstationStateChannel channel = specification.ui().stateChannels().get(index);
			this.addDataSlot(new DataSlot() {
				@Override public int get() {
					return DynamicWorkstationMenu.this.serverWorkstation == null
							? clientUiState[channelIndex]
							: DynamicWorkstationMenu.this.serverWorkstation.uiStateOr(channel.id(), clientUiState[channelIndex]);
				}
				@Override public void set(int value) { clientUiState[channelIndex] = value; }
			});
		}
		for (int word = 0; word < clientLockWords.length; word++) {
			int wordIndex = word;
			this.addDataSlot(new DataSlot() {
				@Override public int get() {
					return DynamicWorkstationMenu.this.serverWorkstation == null
							? clientLockWords[wordIndex]
							: (int) (DynamicWorkstationMenu.this.serverWorkstation.lockedSlotMask()
							>>> (wordIndex * 16)) & 0xFFFF;
				}
				@Override public void set(int value) { clientLockWords[wordIndex] = value & 0xFFFF; }
			});
		}
		this.stationWorkSlots = com.yeyito.littlechemistry.station.StationWorkSlots.add(this::addDataSlot,
				serverWorkstation == null ? null : () -> com.yeyito.littlechemistry.station.WorkstationWorkGate.status(
						serverWorkstation, serverWorkstation.contentId() == null ? null
								: DynamicContentCatalog.find(serverWorkstation.contentId())));
		workstation.startOpen(inventory.player);
	}

	@Override
	public com.yeyito.littlechemistry.station.@org.jspecify.annotations.Nullable StationWorkStatus littleChemistry$stationWork() {
		return stationWorkSlots.received();
	}

	@Override
	public boolean littleChemistry$crank(ServerPlayer player, boolean held) {
		if (serverWorkstation == null || serverWorkstation.stationWork() == null) return false;
		serverWorkstation.stationWork().crank(player.getUUID(), held);
		return true;
	}

	public DynamicWorkstationSpec specification() {
		return specification;
	}

	/** The generated workstation's content name, so recipes can be matched to the open station. */
	public String workstationName() {
		return workstationName;
	}

	public int uiState(String channelId) {
		for (int index = 0; index < specification.ui().stateChannels().size(); index++) {
			if (specification.ui().stateChannels().get(index).id().equals(channelId)) {
				return serverWorkstation == null ? clientUiState[index] : serverWorkstation.uiStateOr(channelId, 0);
			}
		}
		return 0;
	}

	@Override
	public int littleChemistry$getRecipeState() {
		return serverWorkstation == null ? clientRecipeState : serverWorkstation.recipeMenuState();
	}

	@Override
	public boolean littleChemistry$requestRecipe(ServerPlayer player) {
		com.yeyito.littlechemistry.crafting.WorkstationRecipeService manager = com.yeyito.littlechemistry.crafting.WorkstationRecipeService.active();
		DynamicWorkstationButton makeRecipe = specification.ui().buttons().stream()
				.filter(button -> button.role() == DynamicWorkstationButtonRole.MAKE_RECIPE)
				.findFirst().orElse(null);
		return manager != null && serverWorkstation != null && buttonAvailable(makeRecipe)
				&& manager.requestWorkstationRecipe(player, serverWorkstation);
	}

	@Override
	public boolean littleChemistry$isLockedRecipeSlot(int slotIndex) {
		if (slotIndex < 0 || slotIndex >= machineSlots) return false;
		if (serverWorkstation != null) return serverWorkstation.isSlotLocked(slotIndex);
		return (clientLockWords[slotIndex / 16] & (1 << (slotIndex % 16))) != 0;
	}

	@Override
	public boolean clickMenuButton(Player player, int buttonId) {
		if (buttonId >= 0 && buttonId < specification.ui().buttons().size()
				&& player instanceof ServerPlayer serverPlayer && serverWorkstation != null) {
			DynamicWorkstationButton button = specification.ui().buttons().get(buttonId);
			if (button.role() == DynamicWorkstationButtonRole.CUSTOM && !serverWorkstation.isWorkstationLocked()
					&& buttonAvailable(button)) {
				return serverWorkstation.customButton(serverPlayer, button.id());
			}
		}
		return super.clickMenuButton(player, buttonId);
	}

	private boolean buttonAvailable(DynamicWorkstationButton button) {
		if (button == null) return false;
		return (button.visibleChannel() == null || uiState(button.visibleChannel()) != 0)
				&& (button.enabledChannel() == null || uiState(button.enabledChannel()) != 0);
	}

	@Override
	public List<com.yeyito.littlechemistry.screen.DynamicWidget> widgets() {
		return specification.ui().widgets();
	}

	@Override
	public int backdrop() {
		try {
			long rgba = Long.parseUnsignedLong(specification.ui().backgroundColor(), 16);
			return (int) (rgba & 0xFFL) << 24 | (int) (rgba >>> 8);
		} catch (RuntimeException invalid) {
			return com.yeyito.littlechemistry.screen.WidgetPainter.LIGHT_BACKDROP;
		}
	}


	@Override
	public com.yeyito.littlechemistry.screen.WidgetSync widgetSync() {
		return widgetSync;
	}

	@Override
	public DynamicContentDefinition widgetOwner() {
		return DynamicContentCatalog.find(workstationName);
	}

	@Override
	public void widgetAction(ServerPlayer player, int index, double number, String text) {
		com.yeyito.littlechemistry.screen.ScreenHost host = widgetHost();
		if (host == null || player != viewer || serverWorkstation.isWorkstationLocked()) return;
		com.yeyito.littlechemistry.screen.WidgetActions.apply(specification.ui().widgets(), index, number, text, host,
				player, "workstation");
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (widgetSync.bindings().isEmpty() || !(viewer instanceof ServerPlayer serverPlayer)) return;
		com.yeyito.littlechemistry.screen.ScreenHost host = widgetHost();
		if (host != null) {
			widgetSync.serverTick(serverPlayer, containerId,
					com.yeyito.littlechemistry.screen.ScreenValues.server(host, serverPlayer));
		}
	}

	private com.yeyito.littlechemistry.screen.ScreenHost widgetHost() {
		if (serverWorkstation == null || !(serverWorkstation.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) {
			return null;
		}
		DynamicContentDefinition definition = serverWorkstation.workstationDefinition();
		return definition == null ? null
				: new com.yeyito.littlechemistry.screen.ScreenHost.Block(level, serverWorkstation.getBlockPos(), definition);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slotIndex) {
		if (slotIndex < 0 || slotIndex >= slots.size()) return ItemStack.EMPTY;
		Slot sourceSlot = slots.get(slotIndex);
		if (!sourceSlot.mayPickup(player)) return ItemStack.EMPTY;
		ItemStack source = sourceSlot.getItem();
		if (source.isEmpty()) return ItemStack.EMPTY;
		ItemStack original = source.copy();
		if (slotIndex < machineSlots) {
			if (!moveItemStackTo(source, machineSlots, slots.size(), true)) return ItemStack.EMPTY;
		} else if (!moveIntoWorkstation(source)) {
			return ItemStack.EMPTY;
		}
		if (source.isEmpty()) sourceSlot.setByPlayer(ItemStack.EMPTY);
		else sourceSlot.setChanged();
		if (source.getCount() == original.getCount()) return ItemStack.EMPTY;
		sourceSlot.onTake(player, source);
		broadcastChanges();
		return original;
	}

	/** AbstractContainerMenu's merge pass does not call Slot.mayPlace, so heterogeneous machine slots need this. */
	private boolean moveIntoWorkstation(ItemStack source) {
		boolean moved = false;
		for (int index = 0; index < machineSlots && !source.isEmpty(); index++) {
			Slot target = slots.get(index);
			if (!target.hasItem()) continue;
			ItemStack existing = target.getItem();
			if (!ItemStack.isSameItemSameComponents(existing, source)) continue;
			int capacity = target.getMaxStackSize(source);
			int amount = Math.min(source.getCount(), capacity - existing.getCount());
			if (amount <= 0 || !target.mayPlace(source.copyWithCount(amount))) continue;
			existing.grow(amount);
			source.shrink(amount);
			target.setChanged();
			moved = true;
		}
		for (int index = 0; index < machineSlots && !source.isEmpty(); index++) {
			Slot target = slots.get(index);
			if (target.hasItem()) continue;
			int amount = Math.min(source.getCount(), target.getMaxStackSize(source));
			if (amount <= 0 || !target.mayPlace(source.copyWithCount(amount))) continue;
			target.setByPlayer(source.split(amount));
			target.setChanged();
			moved = true;
		}
		return moved;
	}

	@Override
	public boolean stillValid(Player player) {
		// A workstation re-invented with a different layout closes its open screens; reopening shows the new one.
		return serverWorkstation == null || serverWorkstation.isValidWorkstation(player)
				&& sameLayout(serverWorkstation.currentWorkstationSpec());
	}

	private boolean sameLayout(DynamicWorkstationSpec current) {
		return current == specification || current != null && current.equals(specification);
	}

	@Override
	public void removed(Player player) {
		if (serverWorkstation != null && serverWorkstation.stationWork() != null) {
			serverWorkstation.stationWork().crank(player.getUUID(), false);
		}
		if (player instanceof ServerPlayer serverPlayer && serverWorkstation != null) {
			com.yeyito.littlechemistry.screen.WidgetActions.releaseHeld(specification.ui().widgets(), widgetHost(),
					serverPlayer, "workstation");
		}
		super.removed(player);
		workstation.stopOpen(player);
	}
}
