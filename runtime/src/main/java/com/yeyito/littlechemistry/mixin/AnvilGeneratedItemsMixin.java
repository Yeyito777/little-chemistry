package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.crafting.AnvilAiResult;
import com.yeyito.littlechemistry.crafting.ItemIdentity;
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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Generated items keep their identity at the anvil: no renaming into something else, no cross-item repairs. */
@Mixin(AnvilMenu.class)
public abstract class AnvilGeneratedItemsMixin extends ItemCombinerMenu {
	@Shadow @Final private DataSlot cost;
	@Shadow private String itemName;

	protected AnvilGeneratedItemsMixin(MenuType<?> type, int containerId, Inventory inventory,
			ContainerLevelAccess access, ItemCombinerMenuSlotDefinition slots) {
		super(type, containerId, inventory, access, slots);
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
		if ((Object) this instanceof AnvilAiResult host) host.littleChemistry$offerAiResult();
		this.broadcastChanges();
		callback.cancel();
	}
}
