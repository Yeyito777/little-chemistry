package com.yeyito.littlechemistry.art.mixin;

import com.yeyito.littlechemistry.art.DynamicArt;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.painting.Painting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A painting of a deleted invention loaded after the deletion removes itself at its next wall check. */
@Mixin(BlockAttachedEntity.class)
public abstract class PaintingUnboundCarrierMixin {
	@Inject(method = "tickAtCheckInterval", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$removeUnboundPainting(CallbackInfo callback) {
		if ((Object) this instanceof Painting painting && painting.level() instanceof ServerLevel level
				&& !painting.isRemoved() && DynamicArt.isUnboundCarrier(painting.getVariant().value())) {
			DynamicArt.removeUnbound(level, painting);
			callback.cancel();
		}
	}
}
