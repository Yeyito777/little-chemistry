package com.yeyito.littlechemistry.dimension.mixin;

import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Strategy.class)
public interface RealmStrategyAccessor {
	@Mutable
	@Accessor("globalPaletteBitsInMemory")
	void littlechemistry$setGlobalBits(int bits);
}
