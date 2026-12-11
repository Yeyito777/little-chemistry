package com.yeyito.littlechemistry.ladder.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The furnace's own burn time for a fuel (its data-driven COOKING_FUEL, and generated fuels), for the dynamo. */
@Mixin(AbstractFurnaceBlockEntity.class)
public interface FurnaceBurnInvoker {
	@Invoker("getBurnDuration")
	int littleChemistry$burnDuration(ServerLevel level, ItemStack stack);
}
