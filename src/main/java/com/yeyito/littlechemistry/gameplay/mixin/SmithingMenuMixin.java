package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.StationMenuAccess;
import com.yeyito.littlechemistry.crafting.StationMenuState;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SmithingMenu.class)
public abstract class SmithingMenuMixin extends ItemCombinerMenu implements StationMenuAccess {
	@Unique private StationMenuState littleChemistry$state;
	@Unique private boolean littleChemistry$aiResult;
	@Unique private boolean littleChemistry$vanillaResult;

	protected SmithingMenuMixin(MenuType<?> type, int containerId, Inventory inventory, ContainerLevelAccess access,
			ItemCombinerMenuSlotDefinition slots) {
		super(type, containerId, inventory, access, slots);
	}

	@Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;Lnet/minecraft/world/level/Level;)V",
			at = @At("TAIL"))
	private void littleChemistry$initialize(int containerId, Inventory inventory, ContainerLevelAccess access, Level level,
			CallbackInfo callback) {
		littleChemistry$state = new StationMenuState(this, level);
		this.addDataSlot(littleChemistry$state);
		StationMenuState.openInputs(this, 0, 1, 2);
		StationMenuState.wrapResult(this, 3, 0, 1, 2);
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void littleChemistry$createAiResult(CallbackInfo callback) {
		littleChemistry$aiResult = false;
		littleChemistry$vanillaResult = !this.resultSlots.getItem(0).isEmpty();
		if (littleChemistry$vanillaResult || littleChemistry$state == null) return;
		ItemStack result = littleChemistry$state.find();
		if (result.isEmpty()) return;
		littleChemistry$aiResult = true;
		this.resultSlots.setItem(0, result);
		StationMenuState.resendResult(this, 3);
	}

	@Override
	public StationMenuState littleChemistry$stationState() {
		return littleChemistry$state;
	}

	@Override
	public VanillaStation littleChemistry$station() {
		return VanillaStation.SMITHING;
	}

	@Override
	public List<ItemStack> littleChemistry$stationInputs() {
		return List.of(this.inputSlots.getItem(0), this.inputSlots.getItem(1), this.inputSlots.getItem(2));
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
