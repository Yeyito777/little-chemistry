package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Invoked on the server when an entity under one of this content's invented effects damages {@code target} (melee,
 * its projectiles, or anything crediting it as the source), before armor. Return the damage to deal.
 */
public interface EffectAttackBehavior extends DynamicBehavior {
	float effectAttack(DynamicEffectContext effect, LivingEntity target, DamageSource source, float damage);
}
