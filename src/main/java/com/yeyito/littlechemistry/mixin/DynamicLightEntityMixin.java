package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.client.screenfx.DynamicLights;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Entities (and the first-person hand, which uses the player's light) stand in moving light too. */
@Mixin(EntityRenderer.class)
public abstract class DynamicLightEntityMixin {
	@Inject(method = "getPackedLightCoords", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$dynamicLight(Entity entity, float partialTicks, CallbackInfoReturnable<Integer> cir) {
		if (DynamicLights.field().isEmpty()) return;
		int packed = cir.getReturnValueI();
		int lit = DynamicLights.apply(packed, BlockPos.containing(entity.getLightProbePosition(partialTicks)));
		if (lit != packed) cir.setReturnValue(lit);
	}
}
