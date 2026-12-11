package com.yeyito.littlechemistry.ladder.mixin;

import com.yeyito.littlechemistry.crafting.AiCraftingMenuAccess;
import com.yeyito.littlechemistry.crafting.SharedCraftingContainer;
import com.yeyito.littlechemistry.crafting.StationTableWork;
import com.yeyito.littlechemistry.ladder.BenchBlock;
import com.yeyito.littlechemistry.station.StationWorkMenu;
import com.yeyito.littlechemistry.station.StationWorkSlots;
import com.yeyito.littlechemistry.station.StationWorkStatus;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Crafting grids show their station's work, take crank presses, and stay open at the ladder benches. */
@Mixin(CraftingMenu.class)
public abstract class CraftingMenuStationMixin extends AbstractCraftingMenu implements StationWorkMenu {
	@Shadow @Final private ContainerLevelAccess access;
	@Unique private StationWorkSlots littleChemistry$work;

	protected CraftingMenuStationMixin(MenuType<?> menuType, int containerId, int width, int height) {
		super(menuType, containerId, width, height);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V",
			at = @At("TAIL"))
	private void littleChemistry$addStationWork(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$work = StationWorkSlots.add(this::addDataSlot,
				inventory.player instanceof ServerPlayer ? this::littleChemistry$serverStatus : null);
	}

	@Unique
	private @Nullable StationWorkStatus littleChemistry$serverStatus() {
		SharedCraftingContainer table = ((AiCraftingMenuAccess) this).littleChemistry$getSharedTable();
		return table == null ? null : StationTableWork.status(table);
	}

	@Override
	public @Nullable StationWorkStatus littleChemistry$stationWork() {
		return littleChemistry$work == null ? null : littleChemistry$work.received();
	}

	@Override
	public boolean littleChemistry$crank(ServerPlayer player, boolean held) {
		SharedCraftingContainer table = ((AiCraftingMenuAccess) this).littleChemistry$getSharedTable();
		return table != null && StationTableWork.crank(table, player, held);
	}

	/** Shift-click crafts only what the station's work allows (one craft per finished work cycle). */
	@Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$gateQuickCraft(Player player, int slotIndex, CallbackInfoReturnable<ItemStack> result) {
		if (slotIndex == 0 && !this.slots.get(0).mayPickup(player)) result.setReturnValue(ItemStack.EMPTY);
	}

	@Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$benchesStayValid(Player player, CallbackInfoReturnable<Boolean> result) {
		if (access.evaluate((level, pos) -> level.getBlockState(pos).getBlock() instanceof BenchBlock
				&& player.isWithinBlockInteractionRange(pos, 4.0), false)) {
			result.setReturnValue(true);
		}
	}
}
