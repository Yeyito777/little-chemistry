package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.entity.Entity;

/**
 * Invoked on the server once per tick for each entity inside the generated fluid, after the declarative damage, fire,
 * and freezing from its spec. {@code fluid} is the block the entity touched first that tick.
 */
public interface FluidEntityInsideBehavior extends DynamicBehavior {
	void fluidEntityInside(DynamicFluidContext fluid, Entity entity);
}
