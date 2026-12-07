package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Furnaces, smokers, and blast furnaces leave a burnt generated fuel's {@code little_chemistry:craft_remainder} (its
 * bucket or canister) like vanilla leaves a lava bucket's; the shared carrier item has no remainder of its own.
 */
@Mixin(AbstractFurnaceBlockEntity.class)
abstract class FurnaceFuelRemainderMixin {
	@WrapOperation(method = "consumeFuel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/Item;getCraftingRemainder()Lnet/minecraft/world/item/ItemStackTemplate;"))
	private static ItemStackTemplate littleChemistry$fuelRemainder(Item item, Operation<ItemStackTemplate> original,
			@Local(argsOnly = true) ItemStack fuel) {
		ItemStackTemplate own = DynamicContentObjects.CRAFT_REMAINDER == null ? null
				: fuel.get(DynamicContentObjects.CRAFT_REMAINDER);
		return own != null ? own : original.call(item);
	}
}
