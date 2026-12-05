package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.ProgressionPlayers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Placed blocks count toward place objectives (the stack is remembered before placing shrinks it). */
@Mixin(BlockItem.class)
public abstract class BlockItemPlaceMixin {
	@Unique private static final ThreadLocal<ItemStack> littlechemistry$placing = new ThreadLocal<>();

	@Inject(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;", at = @At("HEAD"))
	private void littlechemistry$remember(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (context.getPlayer() instanceof ServerPlayer) littlechemistry$placing.set(context.getItemInHand().copyWithCount(1));
	}

	@Inject(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;", at = @At("RETURN"))
	private void littlechemistry$placed(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		ItemStack placed = littlechemistry$placing.get();
		littlechemistry$placing.remove();
		if (placed != null && cir.getReturnValue().consumesAction() && context.getPlayer() instanceof ServerPlayer player) {
			ProgressionPlayers.placed(player, placed);
		}
	}
}
