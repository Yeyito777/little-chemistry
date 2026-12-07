package com.yeyito.littlechemistry.mixin.plain;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Plain carriers ({@code plain/PlainBlocks}) are bound to definitions at runtime, but vanilla caches light emission,
 * hardness and the tool requirement on each block state at bootstrap; binding rewrites them.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public interface PlainBlockStateAccessor {
	@Mutable
	@Accessor("lightEmission")
	void littleChemistry$setLightEmission(int value);

	@Mutable
	@Accessor("destroySpeed")
	void littleChemistry$setDestroySpeed(float value);

	@Mutable
	@Accessor("requiresCorrectToolForDrops")
	void littleChemistry$setRequiresCorrectToolForDrops(boolean value);
}
