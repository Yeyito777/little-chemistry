package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/**
 * One active invented effect on one entity, on the server. {@code effect.id()} tells which of the content's effects it
 * is; {@code amplifier} is 0 for level I; {@code duration} is the remaining ticks (-1 infinite, 0 for an instant
 * effect or once it has ended). Generated behaviors are shared singletons: keep per-entity state on the entity (e.g.
 * its persistent data or attributes), not in fields.
 */
public record DynamicEffectContext(ServerLevel level, LivingEntity entity, DynamicContentDefinition definition,
		DynamicEffectSpec effect, int amplifier, int duration) {
	public String id() {
		return effect.id();
	}

	/** Level as players read it: 1 for amplifier 0. */
	public int potency() {
		return amplifier + 1;
	}
}
