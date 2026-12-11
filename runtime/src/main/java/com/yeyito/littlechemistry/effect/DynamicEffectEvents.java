package com.yeyito.littlechemistry.effect;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicEffectContext;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Effect callbacks driven from living-entity mixins: damage taken and dealt, and removal. Server thread. */
public final class DynamicEffectEvents {
	private DynamicEffectEvents() {
	}

	/** Lets invented effects on the victim and on the attacker change incoming damage. */
	public static float modifyDamage(LivingEntity victim, ServerLevel level, DamageSource source, float damage) {
		if (!Float.isFinite(damage) || damage <= 0) return damage;
		for (Active active : active(victim, DynamicBehaviorCapability.EFFECT_HURT)) {
			damage = DynamicBehaviorRegistry.effectHurt(active.context(level, victim), source, damage);
			if (damage <= 0) return 0;
		}
		if (source.getEntity() instanceof LivingEntity attacker && attacker != victim) {
			for (Active active : active(attacker, DynamicBehaviorCapability.EFFECT_ATTACK)) {
				damage = DynamicBehaviorRegistry.effectAttack(active.context(level, attacker), victim, source, damage);
				if (damage <= 0) return 0;
			}
		}
		return damage;
	}

	/** Runs end callbacks for invented effects leaving an entity (expired, cured, or removed). */
	public static void removed(LivingEntity entity, Collection<MobEffectInstance> effects) {
		if (!(entity.level() instanceof ServerLevel level)) return;
		for (MobEffectInstance instance : effects) {
			if (!(instance.getEffect().value() instanceof DynamicMobEffect effect)) continue;
			DynamicEffects.EffectBinding binding = effect.binding();
			if (binding == null) continue;
			DynamicBehaviorRegistry.effectEnded(new DynamicEffectContext(level, entity, binding.definition(),
					binding.spec(), instance.getAmplifier(), 0), false);
			com.yeyito.littlechemistry.modifier.ModifierEngine.effectChanged(entity, binding.definition(),
					binding.spec(), instance.getAmplifier(), false);
		}
	}

	private record Active(DynamicEffects.EffectBinding binding, MobEffectInstance instance) {
		DynamicEffectContext context(ServerLevel level, LivingEntity entity) {
			return new DynamicEffectContext(level, entity, binding.definition(), binding.spec(), instance.getAmplifier(),
					instance.getDuration());
		}
	}

	private static List<Active> active(LivingEntity entity, DynamicBehaviorCapability capability) {
		Map<Holder<MobEffect>, MobEffectInstance> effects = entity.getActiveEffectsMap();
		if (effects.isEmpty()) return List.of();
		List<Active> result = null;
		for (Map.Entry<Holder<MobEffect>, MobEffectInstance> entry : effects.entrySet()) {
			if (!(entry.getKey().value() instanceof DynamicMobEffect effect)) continue;
			DynamicEffects.EffectBinding binding = effect.binding();
			if (binding == null || !DynamicBehaviorRegistry.supports(binding.definition(), capability)) continue;
			if (result == null) result = new ArrayList<>(2);
			result.add(new Active(binding, entry.getValue()));
		}
		return result == null ? List.of() : result;
	}
}
