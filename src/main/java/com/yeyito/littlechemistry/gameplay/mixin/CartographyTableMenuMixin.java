package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CartographyTableMenu.class)
public abstract class CartographyTableMenuMixin extends AbstractContainerMenu implements StationMenuAccess {
	@Shadow @Final public Container container;
	@Shadow @Final private ResultContainer resultContainer;
	@Unique private StationMenuState littleChemistry$state;
	@Unique private boolean littleChemistry$aiResult;
	@Unique private boolean littleChemistry$vanillaResult;

	protected CartographyTableMenuMixin(MenuType<?> type, int containerId) {
		super(type, containerId);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, inventory.player.level());
		this.addDataSlot(littleChemistry$state);
		StationMenuState.openInputs(this, 0, 1);
		StationMenuState.wrapResult(this, 2, 0, 1);
	}

	/** Vanilla leaves a stale result when the new inputs are no map recipe, so an invented one is always cleared first. */
	@Inject(method = "slotsChanged", at = @At("HEAD"))
	private void littleChemistry$clearAiResult(Container changed, CallbackInfo callback) {
		if (littleChemistry$aiResult) this.resultContainer.removeItemNoUpdate(2);
		littleChemistry$aiResult = false;
	}

	@Inject(method = "slotsChanged", at = @At("RETURN"))
	private void littleChemistry$createAiResult(Container changed, CallbackInfo callback) {
		littleChemistry$vanillaResult = !this.resultContainer.getItem(2).isEmpty();
		if (littleChemistry$vanillaResult || littleChemistry$state == null) return;
		ItemStack result = littleChemistry$state.find();
		if (result.isEmpty()) return;
		littleChemistry$aiResult = true;
		this.resultContainer.setItem(2, result);
		StationMenuState.resendResult(this, 2);
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.CARTOGRAPHY;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.container.getItem(0), this.container.getItem(1));
	}

	@Override
	public boolean littleChemistry$vanillaHandles() {
		return littleChemistry$vanillaResult;
	}

	@Override
	public boolean littleChemistry$showsAiResult() {
		return littleChemistry$aiResult;
	}

	@Override
	public void littleChemistry$refreshStation() {
		this.slotsChanged(this.container);
	}
}
