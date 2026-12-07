package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockAssemblyRuntime;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiConsumer;

/** A crafting table whose shared grid is inventing a recipe cannot be mined or blown up; its grid drops when it goes. */
@Mixin(BlockBehaviour.class)
public abstract class LockedTableBlockMixin {
	@Inject(method = "getDestroyProgress", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$noLockedTableProgress(BlockState state, net.minecraft.world.entity.player.Player player,
			BlockGetter level, BlockPos pos, CallbackInfoReturnable<Float> result) {
		if (!state.is(Blocks.CRAFTING_TABLE) || !(level instanceof ServerLevel serverLevel)) return;
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager != null && manager.isLocked(serverLevel, lockPosition(level, pos))) result.setReturnValue(0.0F);
	}

	@Inject(method = "onExplosionHit", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$protectLockedTableFromExplosion(BlockState state, ServerLevel level, BlockPos pos,
			Explosion explosion, BiConsumer<ItemStack, BlockPos> onHit, CallbackInfo callback) {
		if (!state.is(Blocks.CRAFTING_TABLE)) return;
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager != null && manager.isLocked(level, lockPosition(level, pos))) callback.cancel();
	}

	@Inject(method = "affectNeighborsAfterRemoval", at = @At("HEAD"))
	private void littleChemistry$dropSharedTableContents(BlockState state, ServerLevel level, BlockPos pos,
			boolean movedByPiston, CallbackInfo callback) {
		AiCraftingManager manager = AiCraftingManager.active();
		if (state.is(Blocks.CRAFTING_TABLE) && manager != null) manager.tableRemoved(level, pos);
	}

	private static BlockPos lockPosition(BlockGetter level, BlockPos pos) {
		DynamicBlockEntity root = DynamicBlockAssemblyRuntime.rootEntity(level, pos);
		return root == null ? pos : root.getBlockPos();
	}
}
