package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SelectableRecipe;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StonecutterMenu.class)
public abstract class StonecutterMenuMixin extends AbstractContainerMenu implements StationMenuAccess {
	@Shadow private SelectableRecipe.SingleInputSet<StonecutterRecipe> recipesForInput;
	@Shadow @Final private Slot inputSlot;
	@Shadow @Final private Slot resultSlot;
	@Shadow @Final public Container container;
	@Unique private StationMenuState littleChemistry$state;
	@Unique private boolean littleChemistry$aiResult;

	protected StonecutterMenuMixin(MenuType<?> type, int containerId) {
		super(type, containerId);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, inventory.player.level());
		this.addDataSlot(littleChemistry$state);
		StationMenuState.wrapResult(this, 1, 0);
	}

	/** Vanilla only reacts to a changed item type; generated items share carriers, so recompute on every change. */
	@Inject(method = "slotsChanged", at = @At("RETURN"))
	private void littleChemistry$createAiResult(Container changed, CallbackInfo callback) {
		boolean had = littleChemistry$aiResult;
		littleChemistry$aiResult = false;
		if (littleChemistry$vanillaHandles() || littleChemistry$state == null) return;
		ItemStack result = littleChemistry$state.find();
		littleChemistry$aiResult = !result.isEmpty();
		if (littleChemistry$aiResult || had) this.resultSlot.set(result);
		if (littleChemistry$aiResult) StationMenuState.resendResult(this, 1);
	}

	@Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$makeRecipe(Player player, int buttonId, CallbackInfoReturnable<Boolean> result) {
		if (buttonId == MAKE_RECIPE_BUTTON_ID && player instanceof ServerPlayer serverPlayer) {
			result.setReturnValue(littleChemistry$requestRecipe(serverPlayer));
		}
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.STONECUTTER;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.inputSlot.getItem());
	}

	@Override
	public boolean littleChemistry$vanillaHandles() {
		return !this.recipesForInput.isEmpty();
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
