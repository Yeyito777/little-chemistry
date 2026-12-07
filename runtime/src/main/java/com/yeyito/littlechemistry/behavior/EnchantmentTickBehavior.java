package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server every tick for each living entity (players and mobs) carrying an item with this enchantment in
 * one of the enchantment's slots. Runs after the enchantment's vanilla {@code minecraft:tick} effects.
 */
public interface EnchantmentTickBehavior extends DynamicBehavior {
	void enchantmentTick(DynamicEnchantmentContext enchantment);
}
