package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server every {@code tickInterval} ticks for each entity under one of this content's invented effects
 * (after the effect's health pulse), and once when an instant effect applies. Return false to end the effect now.
 */
public interface EffectTickBehavior extends DynamicBehavior {
	boolean effectTick(DynamicEffectContext effect);
}
