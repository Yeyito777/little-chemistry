package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu implements StationMenuAccess, com.yeyito.littlechemistry.crafting.AnvilAiResult {
	@Unique private static final int AI_COST = 1;
	@Shadow @Final private DataSlot cost;
	@Shadow private int repairItemCountCost;
	@Unique private StationMenuState littleChemistry$state;
	@Unique private boolean littleChemistry$aiResult;
	@Unique private boolean littleChemistry$vanillaResult;

	protected AnvilMenuMixin(MenuType<?> type, int containerId, Inventory inventory, ContainerLevelAccess access,
			ItemCombinerMenuSlotDefinition slots) {
		super(type, containerId, inventory, access, slots);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, inventory.player.level());
		this.addDataSlot(littleChemistry$state);
		StationMenuState.wrapResult(this, 2, 0, 1);
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void littleChemistry$createAiResult(CallbackInfo callback) {
		littleChemistry$offerAiResult();
	}

	@Override
	public void littleChemistry$offerAiResult() {
		littleChemistry$aiResult = false;
		littleChemistry$vanillaResult = !this.resultSlots.getItem(0).isEmpty() || this.cost.get() >= 40;
		if (littleChemistry$vanillaResult || littleChemistry$state == null) return;
		ItemStack result = littleChemistry$state.find();
		if (result.isEmpty()) return;
		littleChemistry$aiResult = true;
		this.repairItemCountCost = 0;
		this.cost.set(AI_COST);
		this.resultSlots.setItem(0, result);
		StationMenuState.resendResult(this, 2);
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.ANVIL;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.inputSlots.getItem(0), this.inputSlots.getItem(1));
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
		this.createResult();
	}
}
