package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LiveHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Generated hook handlers stay out of entity serialization. Saving calls gameplay methods incidentally (a zombie's
 * save asks isEyeInFluid); a handler there that reads the world can load a chunk in the middle of chunk unloading,
 * which corrupts the unload set (server crash) or, while stopping, waits forever on the closed chunk system.
 */
@Mixin(Entity.class)
abstract class EntitySaveGuardMixin {
	@WrapMethod(method = "saveWithoutId")
	private void littleChemistry$withoutLiveHooks(ValueOutput output, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(output);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}
}
