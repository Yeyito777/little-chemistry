package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.worldgen.DynamicPlantGrowth;

/**
 * Opt-in behavior for a growing plant (a block with {@code DynamicGrowthSpec}) and its tree's leaves: called before each
 * growth step, from random ticks, bone meal, and fruit picking. Return true when the behavior did the step itself (the
 * default step is skipped), false to let it happen.
 */
public interface PlantGrowthBehavior extends DynamicBehavior {
	boolean plantGrow(DynamicPlantGrowth growth);
}
