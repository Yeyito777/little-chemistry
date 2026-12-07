package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicCreatureEvent;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerLevel;

/** Dispatches creature events to the definition's {@code CreatureEventBehavior}, when it has one. */
public final class CreatureEvents {
	private CreatureEvents() {
	}

	public static void fire(ServerLevel level, DynamicCarrierEntity entity, DynamicCreatureEvent event) {
		DynamicContentDefinition definition = entity.definition();
		if (definition == null || !DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.CREATURE_EVENT)) {
			return;
		}
		DynamicBehaviorRegistry.creatureEvent(definition, level, entity, entity.dynamicState(), event);
	}
}
