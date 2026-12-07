package com.yeyito.littlechemistry.fluid;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicFluidContext;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicFluidTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.WeakHashMap;

/** What a generated fluid does to the entities inside it. */
final class DynamicFluidEffects {
	/** Behavior callbacks run once per entity per tick, however many fluid blocks it touches. */
	private static final Map<Entity, Long> LAST_CALLBACK = new WeakHashMap<>();

	private DynamicFluidEffects() {
	}

	static void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
			DynamicContentDefinition definition) {
		DynamicFluidSpec spec = definition.fluid();
		switch (spec.temperature()) {
			case HOT -> {
				effects.apply(InsideBlockEffectType.CLEAR_FREEZE);
				effects.apply(InsideBlockEffectType.LAVA_IGNITE);
			}
			case COLD -> {
				effects.apply(InsideBlockEffectType.FREEZE);
				effects.apply(InsideBlockEffectType.EXTINGUISH);
			}
			case NORMAL -> {
			}
		}
		if (spec.extinguishes() && spec.temperature() != DynamicFluidTemperature.HOT) {
			effects.apply(InsideBlockEffectType.EXTINGUISH);
		}
		if (!(level instanceof ServerLevel serverLevel)) return;
		if (spec.damage() > 0.0F) {
			DamageSource source = switch (spec.temperature()) {
				case HOT -> entity.damageSources().lava();
				case COLD -> entity.damageSources().freeze();
				case NORMAL -> entity.damageSources().magic();
			};
			// Invulnerability frames limit this to one hit per half second however many blocks the entity touches.
			if (spec.temperature() != DynamicFluidTemperature.HOT || !entity.fireImmune()) {
				entity.hurtServer(serverLevel, source, spec.damage());
			}
		}
		long tick = serverLevel.getGameTime();
		synchronized (LAST_CALLBACK) {
			Long last = LAST_CALLBACK.get(entity);
			if (last != null && last == tick) return;
			LAST_CALLBACK.put(entity, tick);
		}
		DynamicBehaviorRegistry.fluidEntityInside(new DynamicFluidContext(serverLevel, pos.immutable(),
				level.getFluidState(pos), definition), entity);
	}
}
