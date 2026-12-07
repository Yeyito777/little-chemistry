package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.damagesource.DamageSource;

/**
 * Invoked before a generated entity (mob or vehicle) takes damage, so it can resist, amplify, or ignore it, or handle
 * a hit its own way (break apart into parts, then {@code discard()} and return 0). {@link EntityHurtBehavior} and
 * {@link EntityDeathBehavior} still run afterwards for damage that is applied.
 */
public interface EntityDamageBehavior extends DynamicBehavior {
	/** Returns the damage to apply: {@code amount} unchanged, more, less, or 0 (or less) to take no damage at all. */
	float entityDamage(DynamicGeneratedEntityContext context, DamageSource source, float amount);
}
