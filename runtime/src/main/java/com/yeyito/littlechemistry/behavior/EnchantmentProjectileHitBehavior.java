package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;

/**
 * Invoked on the server when a projectile fired from the enchanted bow, crossbow, or thrown weapon hits an entity
 * ({@code EntityHitResult}, after damage) or a block ({@code BlockHitResult}). The context's stack is the weapon that
 * fired it; {@code owner} is the shooter.
 */
public interface EnchantmentProjectileHitBehavior extends DynamicBehavior {
	void enchantmentProjectileHit(DynamicEnchantmentContext enchantment, Projectile projectile, HitResult hit);
}
