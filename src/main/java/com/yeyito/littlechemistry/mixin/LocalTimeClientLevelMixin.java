package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LocalTime;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/** Local time ({@link LocalTime}) for the client's own entity ticking, so animation follows the server. */
@Mixin(ClientLevel.class)
abstract class LocalTimeClientLevelMixin {
	@WrapMethod(method = "tickNonPassenger")
	private void littleChemistry$localTime(Entity entity, Operation<Void> original) {
		int ticks = LocalTime.entityTicks((ClientLevel) (Object) this, entity);
		if (ticks == 1) {
			original.call(entity);
			return;
		}
		if (ticks == 0) {
			LocalTime.holdStill(entity);
			return;
		}
		for (int i = 0; i < ticks && !entity.isRemoved(); i++) original.call(entity);
	}
}
