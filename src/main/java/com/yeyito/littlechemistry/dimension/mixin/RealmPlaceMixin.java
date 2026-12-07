package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.RealmRulesEngine;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Realm build rules: players may only place the blocks a level allows. */
@Mixin(BlockItem.class)
public abstract class RealmPlaceMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void littlechemistry$placeRule(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> callback) {
		BlockItem self = (BlockItem) (Object) this;
		if (!RealmRulesEngine.mayPlace(context.getPlayer(), context.getLevel(), context.getClickedPos(),
				self.getBlock().defaultBlockState())) {
			callback.setReturnValue(InteractionResult.FAIL);
		}
	}
}
