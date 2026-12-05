package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.damagesource.DamageSource;

/**
 * Invoked on the server when an entity under one of this content's invented effects is about to take damage, before
 * armor and resistance. Return the damage to take: {@code damage} unchanged, reduced, increased, or 0 to shrug it off.
 */
public interface EffectHurtBehavior extends DynamicBehavior {
	float effectHurt(DynamicEffectContext effect, DamageSource source, float damage);
}
