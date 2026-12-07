package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockFire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fire catches on, spreads along, clings to, and burns away generated blocks with their definition's own odds (vanilla
 * reads odds per block type, and one carrier block serves every generated block).
 */
@Mixin(FireBlock.class)
public abstract class FireBlockDynamicMixin {
	@Shadow protected abstract boolean canBurn(BlockState state);

	@Inject(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I",
			at = @At("RETURN"), cancellable = true)
	private void littleChemistry$generatedIgniteOdds(LevelReader level, BlockPos position,
			CallbackInfoReturnable<Integer> callback) {
		int odds = DynamicBlockFire.igniteOddsAround(level, position);
		if (odds > callback.getReturnValueI()) callback.setReturnValue(odds);
	}

	@Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$generatedBurnOut(Level level, BlockPos position, int chance, RandomSource random,
			int age, CallbackInfo callback) {
		if (DynamicBlockFire.burnOut(level, position, chance, random, age)) callback.cancel();
	}

	@Inject(method = "isValidFireLocation", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$burnsBesideGenerated(BlockGetter level, BlockPos position,
			CallbackInfoReturnable<Boolean> callback) {
		if (!callback.getReturnValueZ() && DynamicBlockFire.flammableAround(level, position)) callback.setReturnValue(true);
	}

	/** Fire beside a flammable generated block clings to its side, like on a wooden wall. */
	@Inject(method = "getStateForPlacement(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)"
			+ "Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$clingToGenerated(BlockGetter level, BlockPos position,
			CallbackInfoReturnable<BlockState> callback) {
		if (!DynamicBlockFire.flammableAround(level, position)) return;
		FireBlock self = (FireBlock) (Object) this;
		BlockPos below = position.below();
		if (burns(level, below) || level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
			callback.setReturnValue(self.defaultBlockState());
			return;
		}
		BlockState result = self.defaultBlockState();
		for (Direction direction : Direction.values()) {
			BooleanProperty property = FireBlock.PROPERTY_BY_DIRECTION.get(direction);
			if (property != null) result = result.setValue(property, burns(level, position.relative(direction)));
		}
		callback.setReturnValue(result);
	}

	/** Old fire dies unless what is below it burns; a flammable generated block below keeps it alive too. */
	@Redirect(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/FireBlock;canBurn(Lnet/minecraft/world/level/block/state/BlockState;)Z"))
	private boolean littleChemistry$generatedFuelBelow(FireBlock self, BlockState below, BlockState state,
			ServerLevel level, BlockPos position, RandomSource random) {
		return canBurn(below) || DynamicBlockFire.flammable(level, position.below());
	}

	private boolean burns(BlockGetter level, BlockPos position) {
		return canBurn(level.getBlockState(position)) || DynamicBlockFire.flammable(level, position);
	}
}
