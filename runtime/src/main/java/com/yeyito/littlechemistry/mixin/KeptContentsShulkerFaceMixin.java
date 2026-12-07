package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.KeptBlockContents;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hoppers cannot push a generated block holding kept items into a shulker box. */
@Mixin(ShulkerBoxBlockEntity.class)
abstract class KeptContentsShulkerFaceMixin {
	@Inject(method = "canPlaceItemThroughFace", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$refusePacked(int slot, ItemStack stack, Direction direction,
			CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ() && KeptBlockContents.isPacked(stack)) result.setReturnValue(false);
	}
}
