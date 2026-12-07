package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Brewing fuel and reagents leave a generated stack's {@code little_chemistry:craft_remainder} when spent. */
@Mixin(BrewingStandBlockEntity.class)
abstract class BrewingStandRemainderMixin {
	@WrapOperation(method = {"serverTick", "doBrew"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/Item;getCraftingRemainder()Lnet/minecraft/world/item/ItemStackTemplate;"))
	private static ItemStackTemplate littleChemistry$spentRemainder(Item item, Operation<ItemStackTemplate> original,
			@Local(ordinal = 0) ItemStack spent) {
		ItemStackTemplate own = DynamicContentObjects.CRAFT_REMAINDER == null ? null
				: spent.get(DynamicContentObjects.CRAFT_REMAINDER);
		return own != null ? own : original.call(item);
	}
}
