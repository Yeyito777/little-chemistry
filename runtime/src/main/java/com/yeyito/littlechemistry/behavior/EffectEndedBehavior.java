package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server when one of this content's invented effects leaves an entity: it ran out, was cured (milk,
 * {@code /effect clear}, a totem), or the entity died or was discarded ({@code died} true). Attribute modifiers are
 * already removed by the engine.
 */
public interface EffectEndedBehavior extends DynamicBehavior {
	void effectEnded(DynamicEffectContext effect, boolean died);
}
