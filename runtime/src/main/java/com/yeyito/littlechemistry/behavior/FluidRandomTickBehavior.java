package com.yeyito.littlechemistry.behavior;

import net.minecraft.util.RandomSource;

/**
 * Invoked on the server for random ticks of the generated fluid (about every 68 seconds per block, like crop growth):
 * slow effects such as cooling into a solid, dissolving nearby blocks, or evaporating.
 */
public interface FluidRandomTickBehavior extends DynamicBehavior {
	void fluidRandomTick(DynamicFluidContext fluid, RandomSource random);
}
