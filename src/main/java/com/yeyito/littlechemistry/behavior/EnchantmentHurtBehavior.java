package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.damagesource.DamageSource;

/**
 * Invoked on the server after the wearer/holder took damage from any source while the enchanted item is in one of the
 * enchantment's slots. {@code damage} is what was actually taken after armor and protection; {@code source.getEntity()}
 * is the attacker, if any. Runs once per enchanted item.
 */
public interface EnchantmentHurtBehavior extends DynamicBehavior {
	void enchantmentHurt(DynamicEnchantmentContext enchantment, DamageSource source, float damage);
}
