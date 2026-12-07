package com.yeyito.littlechemistry.behavior;

/**
 * Server callback for the engine's creature mechanics (taming, commands, breeding, growing up, boss phases, minions,
 * mounting): add custom effects on top of the declarative {@code DynamicCreatureSpec} without re-implementing them.
 */
public interface CreatureEventBehavior extends DynamicBehavior {
	void creatureEvent(DynamicGeneratedEntityContext entity, DynamicCreatureEvent event);
}
