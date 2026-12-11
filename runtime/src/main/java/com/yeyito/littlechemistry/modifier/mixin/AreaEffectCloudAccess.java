package com.yeyito.littlechemistry.modifier.mixin;

import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Puddles a modifier leaves never affect the bearer that left them. */
@Mixin(AreaEffectCloud.class)
public interface AreaEffectCloudAccess {
	@Accessor("victims")
	Map<Entity, Integer> littleChemistry$victims();
}
