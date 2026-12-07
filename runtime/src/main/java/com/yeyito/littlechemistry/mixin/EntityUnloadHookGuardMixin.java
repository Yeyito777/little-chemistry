package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LiveHooks;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Entity sections unload and save outside entity serialization too: unloading calls each entity's removal path
 * (setRemoved, onRemoval, passenger and leash cleanup). Generated hook handlers stay out of all of it, for the reason in
 * {@link ChunkUnloadHookGuardMixin}.
 */
@Mixin(PersistentEntitySectionManager.class)
abstract class EntityUnloadHookGuardMixin {
	@WrapMethod(method = "processUnloads")
	private void littleChemistry$unloadWithoutLiveHooks(Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call();
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "autoSave")
	private void littleChemistry$autoSaveWithoutLiveHooks(Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call();
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "saveAll")
	private void littleChemistry$saveAllWithoutLiveHooks(Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call();
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}
}
