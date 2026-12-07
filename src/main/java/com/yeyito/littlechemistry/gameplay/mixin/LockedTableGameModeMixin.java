package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockAssemblyRuntime;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Players cannot break a crafting table whose grid is inventing a recipe. */
@Mixin(ServerPlayerGameMode.class)
public abstract class LockedTableGameModeMixin {
	@Shadow protected ServerLevel level;

	@Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$protectLockedTable(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
		DynamicBlockEntity root = DynamicBlockAssemblyRuntime.rootEntity(level, pos);
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager != null && manager.isLocked(level, root == null ? pos : root.getBlockPos())) {
			result.setReturnValue(false);
		}
	}
}
