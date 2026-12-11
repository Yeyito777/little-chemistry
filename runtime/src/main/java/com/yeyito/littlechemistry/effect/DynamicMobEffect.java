package com.yeyito.littlechemistry.effect;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicEffectContext;
import com.yeyito.littlechemistry.content.DynamicEffectAttribute;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicParticleType;
import com.yeyito.littlechemistry.particle.DynamicParticleOptions;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.flag.FeatureFlagSet;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/**
 * One registered mob-effect carrier. Every property the game reads (name, category, colour, particles, attribute
 * modifiers, ticking, instant application) comes from the invented effect bound to its slot, so a new effect is live on
 * the server and every client the moment the catalog binds it. Unbound, it is hidden from commands and removes itself
 * from any entity on its next tick (a deleted effect's instances end cleanly, including saved ones loaded later).
 */
public final class DynamicMobEffect extends MobEffect {
	private static final int AMBIENT_ALPHA = 38;
	private final int slot;
	private final String unboundDescription;

	DynamicMobEffect(int slot) {
		super(MobEffectCategory.NEUTRAL, 0xFFFFFF);
		this.slot = slot;
		this.unboundDescription = "effect.little_chemistry.effect_" + slot;
	}

	public int slot() {
		return slot;
	}

	public DynamicEffects.@Nullable EffectBinding binding() {
		return DynamicEffects.effectBinding(slot);
	}

	private @Nullable DynamicEffectSpec spec() {
		DynamicEffects.EffectBinding binding = DynamicEffects.effectBinding(slot);
		return binding == null ? null : binding.spec();
	}

	/** The invented name doubles as the description key: an unknown key renders as itself in every translated place. */
	@Override
	public String getDescriptionId() {
		DynamicEffectSpec spec = spec();
		return spec == null ? unboundDescription : spec.displayName();
	}

	@Override
	public Component getDisplayName() {
		DynamicEffectSpec spec = spec();
		return spec == null ? Component.translatable(unboundDescription) : Component.literal(spec.displayName());
	}

	@Override
	public MobEffectCategory getCategory() {
		DynamicEffectSpec spec = spec();
		return spec == null ? MobEffectCategory.NEUTRAL : spec.category().vanilla();
	}

	@Override
	public boolean isBeneficial() {
		return getCategory() == MobEffectCategory.BENEFICIAL;
	}

	@Override
	public int getColor() {
		DynamicEffectSpec spec = spec();
		return spec == null ? 0xFFFFFF : spec.color();
	}

	@Override
	public boolean isEnabled(FeatureFlagSet enabledFeatures) {
		return spec() != null && super.isEnabled(enabledFeatures);
	}

	@Override
	public boolean isInstantaneous() {
		DynamicEffectSpec spec = spec();
		return spec != null && spec.instant();
	}

	@Override
	public ParticleOptions createParticleOptions(MobEffectInstance instance) {
		DynamicEffects.EffectBinding binding = binding();
		int alpha = instance.isAmbient() ? AMBIENT_ALPHA : 255;
		if (binding == null || binding.spec().particle() == null) {
			return ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.color(alpha, getColor()));
		}
		String particle = binding.spec().particle();
		try {
			if (particle.startsWith("custom:")) return DynamicParticleOptions.of(binding.definition(), particle.substring(7));
			return DynamicParticleType.vanilla(particle);
		} catch (IllegalArgumentException missing) {
			return ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.color(alpha, getColor()));
		}
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int tickCount, int amplifier) {
		DynamicEffects.EffectBinding binding = binding();
		if (binding == null) return true; // Removes the stale instance at once.
		DynamicEffectSpec spec = binding.spec();
		if (spec.pulse() == 0 && !DynamicBehaviorRegistry.supports(binding.definition(), DynamicBehaviorCapability.EFFECT_TICK)) {
			return false;
		}
		return Math.floorMod(tickCount, spec.tickInterval()) == 0;
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity mob, int amplifier) {
		DynamicEffects.EffectBinding binding = binding();
		if (binding == null) return false;
		MobEffectInstance instance = mob.getEffect(binding.holder());
		int duration = instance == null ? 0 : instance.getDuration();
		pulse(level, mob, binding.spec(), amplifier, 1.0);
		if (!mob.isAlive()) return true;
		return DynamicBehaviorRegistry.effectTick(new DynamicEffectContext(level, mob, binding.definition(), binding.spec(),
				amplifier, duration));
	}

	@Override
	public void applyInstantaneousEffect(ServerLevel level, @Nullable Entity source, @Nullable Entity owner, LivingEntity mob,
			int amplification, double scale) {
		DynamicEffects.EffectBinding binding = binding();
		if (binding == null) return;
		pulse(level, mob, binding.spec(), amplification, scale);
		if (mob.isAlive()) {
			DynamicBehaviorRegistry.effectTick(new DynamicEffectContext(level, mob, binding.definition(), binding.spec(),
					amplification, 0));
		}
	}

	private static void pulse(ServerLevel level, LivingEntity mob, DynamicEffectSpec spec, int amplifier, double scale) {
		if (spec.pulse() == 0) return;
		float amount = (float) (spec.pulse() * (amplifier + 1) * scale);
		if (amount > 0) {
			mob.heal(amount);
			return;
		}
		float damage = -amount;
		if (!spec.lethal()) damage = Math.min(damage, mob.getHealth() - 1.0F);
		if (damage > 0) mob.hurtServer(level, mob.damageSources().magic(), damage);
	}

	@Override
	public void onEffectStarted(LivingEntity mob, int amplifier) {
		DynamicEffects.EffectBinding binding = binding();
		if (binding == null || !(mob.level() instanceof ServerLevel level)) return;
		MobEffectInstance instance = mob.getEffect(binding.holder());
		DynamicBehaviorRegistry.effectStarted(new DynamicEffectContext(level, mob, binding.definition(), binding.spec(),
				amplifier, instance == null ? 0 : instance.getDuration()));
		com.yeyito.littlechemistry.modifier.ModifierEngine.effectChanged(mob, binding.definition(), binding.spec(),
				amplifier, true);
	}

	@Override
	public void onMobRemoved(ServerLevel level, LivingEntity mob, int amplifier, Entity.RemovalReason reason) {
		DynamicEffects.EffectBinding binding = binding();
		if (binding == null) return;
		DynamicBehaviorRegistry.effectEnded(new DynamicEffectContext(level, mob, binding.definition(), binding.spec(),
				amplifier, 0), true);
	}

	/** Modifier ids are per slot and attribute, so removal works even after the definition changed or was deleted. */
	public Identifier modifierId(Holder<Attribute> attribute) {
		Identifier attributeId = attribute.unwrapKey().map(key -> key.identifier())
				.orElse(Engine.id("unknown"));
		return Engine.id("effect_" + slot + "/" + attributeId.getNamespace() + "/" + attributeId.getPath());
	}

	@Override
	public void createModifiers(int amplifier, BiConsumer<Holder<Attribute>, AttributeModifier> consumer) {
		DynamicEffectSpec spec = spec();
		if (spec == null) return;
		for (DynamicEffectAttribute attribute : spec.attributes()) {
			Holder<Attribute> holder = attribute.holder();
			if (holder == null) continue;
			consumer.accept(holder, new AttributeModifier(modifierId(holder), attribute.amount() * (amplifier + 1),
					attribute.vanillaOperation()));
		}
	}

	@Override
	public void addAttributeModifiers(AttributeMap attributes, int amplifier) {
		createModifiers(amplifier, (holder, modifier) -> {
			AttributeInstance instance = attributes.getInstance(holder);
			if (instance == null) return;
			instance.removeModifier(modifier.id());
			instance.addPermanentModifier(modifier);
		});
	}

	@Override
	public void removeAttributeModifiers(AttributeMap attributes) {
		for (Holder<Attribute> holder : BuiltInRegistries.ATTRIBUTE.asHolderIdMap()) {
			Identifier id = modifierId(holder);
			if (!attributes.hasModifier(holder, id)) continue;
			AttributeInstance instance = attributes.getInstance(holder);
			if (instance != null) instance.removeModifier(id);
		}
	}
}
