package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LiveHooks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Generated hook handlers stay out of block-entity serialization, like entity saves ({@link EntitySaveGuardMixin}).
 * Block entities are saved while their chunk unloads and from other threads' save paths; a handler that reads the
 * world from inside a save can load a chunk mid-unload. Every ValueOutput save entry point is covered; nesting is
 * counted, so one save calling another is fine.
 */
@Mixin(BlockEntity.class)
abstract class BlockEntitySaveGuardMixin {
	@WrapMethod(method = "saveWithFullMetadata(Lnet/minecraft/world/level/storage/ValueOutput;)V")
	private void littleChemistry$fullWithoutLiveHooks(ValueOutput output, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(output);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "saveWithId(Lnet/minecraft/world/level/storage/ValueOutput;)V")
	private void littleChemistry$withIdWithoutLiveHooks(ValueOutput output, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(output);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "saveWithoutMetadata(Lnet/minecraft/world/level/storage/ValueOutput;)V")
	private void littleChemistry$withoutMetadataWithoutLiveHooks(ValueOutput output, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(output);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "saveCustomOnly(Lnet/minecraft/world/level/storage/ValueOutput;)V")
	private void littleChemistry$customOnlyWithoutLiveHooks(ValueOutput output, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(output);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}
}
