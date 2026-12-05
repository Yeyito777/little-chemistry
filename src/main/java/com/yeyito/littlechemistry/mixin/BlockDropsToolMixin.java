package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicBlockDropsContext;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.crafting.GeneratedIngredientMatching;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** Lets a generated tool's {@code BlockDropsBehavior} rewrite the drops of blocks it breaks (auto-smelt, extra drops). */
@Mixin(Block.class)
abstract class BlockDropsToolMixin {
	@Inject(method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;"
			+ "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;"
			+ "Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemInstance;)Ljava/util/List;",
			at = @At("RETURN"), cancellable = true)
	private static void littleChemistry$toolDrops(BlockState state, ServerLevel level, BlockPos position,
			@Nullable BlockEntity blockEntity, @Nullable Entity breaker, ItemInstance tool,
			CallbackInfoReturnable<List<ItemStack>> result) {
		if (!(tool instanceof ItemStack stack) || !GeneratedIngredientMatching.isCarrier(stack)) return;
		List<ItemStack> drops = result.getReturnValue();
		if (drops == null || drops.isEmpty()) return;
		var definition = DynamicContentObjects.definition(stack);
		if (definition == null) return;
		DynamicBlockDropsContext context = new DynamicBlockDropsContext(level, position, state, blockEntity, breaker,
				stack, new ArrayList<>(drops), definition);
		List<ItemStack> replaced = DynamicBehaviorRegistry.blockDrops(context);
		List<ItemStack> cleaned = new ArrayList<>(replaced.size());
		for (ItemStack drop : replaced) if (drop != null && !drop.isEmpty()) cleaned.add(drop);
		result.setReturnValue(cleaned);
	}
}
