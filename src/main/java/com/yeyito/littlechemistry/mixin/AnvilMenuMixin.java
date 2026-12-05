package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.crafting.ItemIdentity;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu implements StationMenuAccess {
	@Unique private static final int AI_COST = 1;
	@Shadow @Final private DataSlot cost;
	@Shadow private int repairItemCountCost;
	@Shadow private String itemName;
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

	/**
	 * Players cannot rename items (a renamed ingredient could pass itself off as something else); only name tags take
	 * new names. Refused here so even a modded client's rename packet changes nothing.
	 */
	@Inject(method = "setItemName", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$refuseRename(String name, CallbackInfoReturnable<Boolean> callback) {
		if (!ItemIdentity.anvilMayName(this.inputSlots.getItem(0), name)) callback.setReturnValue(false);
	}

	/** A name accepted for an earlier input (a name tag, then swapped for dirt) must not carry over to the new one. */
	@Inject(method = "createResult", at = @At("HEAD"))
	private void littleChemistry$dropStaleName(CallbackInfo callback) {
		ItemStack input = this.inputSlots.getItem(0);
		if (!ItemIdentity.anvilMayName(input, this.itemName)) this.itemName = input.getHoverName().getString();
	}

	/** Different generated items share one carrier item, so vanilla would repair one with the other. */
	@Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$keepGeneratedItemsApart(CallbackInfo callback) {
		ItemStack input = this.inputSlots.getItem(0);
		ItemStack addition = this.inputSlots.getItem(1);
		if (input.isEmpty() || addition.isEmpty() || !input.is(addition.getItem())
				|| java.util.Objects.equals(input.get(DynamicContentObjects.CONTENT_ID),
						addition.get(DynamicContentObjects.CONTENT_ID))
				|| com.yeyito.littlechemistry.enchantment.DynamicEnchantments.isTome(addition)) return;
		this.resultSlots.setItem(0, ItemStack.EMPTY);
		this.cost.set(0);
		littleChemistry$offerAiResult();
		this.broadcastChanges();
		callback.cancel();
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void littleChemistry$createAiResult(CallbackInfo callback) {
		littleChemistry$offerAiResult();
	}

	@Unique
	private void littleChemistry$offerAiResult() {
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
