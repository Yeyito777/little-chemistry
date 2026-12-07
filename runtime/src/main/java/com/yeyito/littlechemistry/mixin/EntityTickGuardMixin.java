package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.live.TickGuard;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

/** An entity tick that fails inside Little Chemistry code is skipped instead of crashing the game (see TickGuard). */
@Mixin(Level.class)
abstract class EntityTickGuardMixin {
	@WrapOperation(method = "guardEntityTick", at = @At(value = "INVOKE",
			target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"))
	private <T> void littleChemistry$guardEntityTick(Consumer<T> tick, T entity, Operation<Void> original) {
		try {
			original.call(tick, entity);
		} catch (Throwable failure) {
			TickGuard.handle(failure, "entity");
		}
	}
}
