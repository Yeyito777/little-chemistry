package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockTraits;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Generated blocks marked climbable are ladders: entities inside climb them, sneak to hold, and fall-reset on them. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbableBlockMixin {
	@Shadow private Optional<BlockPos> lastClimbablePos;

	@Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$climbGeneratedBlock(CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ()) return;
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.isSpectator()) return;
		BlockState state = self.getInBlockState();
		if (self.isFallFlying() && state.is(BlockTags.CAN_GLIDE_THROUGH)) return;
		BlockPos position = self.blockPosition();
		if (DynamicBlockTraits.climbable(self.level(), position, state)) {
			lastClimbablePos = Optional.of(position);
			result.setReturnValue(true);
		}
	}
}
