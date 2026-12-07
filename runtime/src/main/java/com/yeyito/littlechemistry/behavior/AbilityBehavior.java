package com.yeyito.littlechemistry.behavior;

/**
 * Opt-in callback for the abilities a content declares in its {@code DynamicAbilitySpec}. The server calls it after
 * checking scope, cooldown, and meter costs; return true when the ability happened (the costs are then paid and the
 * cooldown starts) or false when it could not (nothing is spent, e.g. no target in reach).
 */
public interface AbilityBehavior extends DynamicBehavior {
	boolean activateAbility(DynamicAbilityContext context);
}
