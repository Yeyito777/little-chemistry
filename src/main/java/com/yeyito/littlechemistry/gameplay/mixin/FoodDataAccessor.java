package com.yeyito.littlechemistry.gameplay.mixin;

import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exhaustion has no getter; the food HUD sync reads it to show how close the next drop is. */
@Mixin(FoodData.class)
public interface FoodDataAccessor {
	@Accessor("exhaustionLevel")
	float littleChemistry$exhaustion();
}
