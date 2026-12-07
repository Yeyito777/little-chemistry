package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/**
 * Invoked on the server after the holder hits {@code victim} in melee with the enchanted weapon (after vanilla
 * {@code minecraft:post_attack} effects). Hits by projectiles fired from it go to {@link EnchantmentProjectileHitBehavior}.
 */
public interface EnchantmentAttackBehavior extends DynamicBehavior {
	void enchantmentAttack(DynamicEnchantmentContext enchantment, Entity victim, DamageSource source);
}
