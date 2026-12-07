package com.yeyito.littlechemistry.behavior;

/** Invoked on the server when one of this content's invented effects is newly applied to an entity (not on refresh). */
public interface EffectStartedBehavior extends DynamicBehavior {
	void effectStarted(DynamicEffectContext effect);
}
