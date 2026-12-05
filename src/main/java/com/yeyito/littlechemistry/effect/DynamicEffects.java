package com.yeyito.littlechemistry.effect;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicPotionEffect;
import com.yeyito.littlechemistry.content.DynamicPotionSpec;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Invented status effects and potions. A fixed pool of {@link DynamicEffectSpec#SLOTS} mob-effect carriers
 * ({@code little_chemistry:effect_<n>}) and {@link DynamicPotionSpec#SLOTS} potion carriers
 * ({@code little_chemistry:potion_<n>}) is registered at bootstrap, so the registries the client receives at join never
 * change; the catalog binds each generated effect and potion to its slot on the server and every client. An unbound
 * effect carrier removes itself from any entity on its next tick; an unbound potion has no effects.
 *
 * <p>Generated behaviors use the static helpers here to apply effects from food, armor, fluids, weapons, or anything
 * else: {@code DynamicEffects.apply(entity, "quicksilver_poisoning", 200, 0)}. Ids are an invented effect's id (bare or
 * {@code little_chemistry:<id>}) or any vanilla/modded effect's full id. The registries also accept
 * {@code little_chemistry:<id>} directly, so {@code /effect give @s little_chemistry:quicksilver_poisoning} and
 * {@code BuiltInRegistries.MOB_EFFECT.get(...)} work.</p>
 */
public final class DynamicEffects {
	private static final DynamicMobEffect[] EFFECTS = new DynamicMobEffect[DynamicEffectSpec.SLOTS];
	@SuppressWarnings("unchecked")
	private static final Holder<MobEffect>[] EFFECT_HOLDERS = new Holder[DynamicEffectSpec.SLOTS];
	private static final DynamicPotion[] POTIONS = new DynamicPotion[DynamicPotionSpec.SLOTS];
	@SuppressWarnings("unchecked")
	private static final Holder<Potion>[] POTION_HOLDERS = new Holder[DynamicPotionSpec.SLOTS];
	private static volatile Binding binding = Binding.EMPTY;

	/** One bound effect carrier. */
	public record EffectBinding(DynamicContentDefinition definition, DynamicEffectSpec spec, Holder<MobEffect> holder) {
	}

	/** One bound potion carrier and its resolved effect instances. */
	public record PotionBinding(DynamicContentDefinition definition, DynamicPotionSpec spec, Holder<Potion> holder,
			List<MobEffectInstance> effects) {
	}

	private record Binding(EffectBinding[] effects, PotionBinding[] potions, Map<String, EffectBinding> effectsById,
			Map<String, PotionBinding> potionsById, List<PotionBinding> boundPotions) {
		static final Binding EMPTY = new Binding(new EffectBinding[DynamicEffectSpec.SLOTS],
				new PotionBinding[DynamicPotionSpec.SLOTS], Map.of(), Map.of(), List.of());
	}

	private DynamicEffects() {
	}

	public static void register() {
		for (int slot = 0; slot < DynamicEffectSpec.SLOTS; slot++) {
			EFFECTS[slot] = new DynamicMobEffect(slot);
			EFFECT_HOLDERS[slot] = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
					LittleChemistry.id("effect_" + slot), (MobEffect) EFFECTS[slot]);
		}
		for (int slot = 0; slot < DynamicPotionSpec.SLOTS; slot++) {
			POTIONS[slot] = new DynamicPotion(slot);
			POTION_HOLDERS[slot] = Registry.registerForHolder(BuiltInRegistries.POTION,
					LittleChemistry.id("potion_" + slot), (Potion) POTIONS[slot]);
		}
	}

	/** Binds carriers to the catalog's effects and potions; called whenever this process's catalog changes. */
	public static void rebind(Collection<DynamicContentDefinition> definitions) {
		if (EFFECT_HOLDERS[0] == null) return; // Unit tests without the mod's bootstrap.
		EffectBinding[] effects = new EffectBinding[DynamicEffectSpec.SLOTS];
		Map<String, EffectBinding> effectsById = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAlchemy alchemy = definition.alchemy();
			if (alchemy == null) continue;
			for (DynamicEffectSpec spec : alchemy.effects()) {
				if (spec.slot() < 0 || spec.slot() >= effects.length) continue;
				EffectBinding bound = new EffectBinding(definition, spec, EFFECT_HOLDERS[spec.slot()]);
				effects[spec.slot()] = bound;
				effectsById.put(spec.id(), bound);
			}
		}
		PotionBinding[] potions = new PotionBinding[DynamicPotionSpec.SLOTS];
		Map<String, PotionBinding> potionsById = new HashMap<>();
		List<PotionBinding> bound = new ArrayList<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAlchemy alchemy = definition.alchemy();
			if (alchemy == null) continue;
			for (DynamicPotionSpec spec : alchemy.potions()) {
				if (spec.slot() < 0 || spec.slot() >= potions.length) continue;
				List<MobEffectInstance> instances = new ArrayList<>();
				for (DynamicPotionEffect effect : spec.effects()) {
					Holder<MobEffect> holder = resolveEffect(effect.effectId(), effectsById);
					if (holder != null) instances.add(new MobEffectInstance(holder, effect.durationTicks(), effect.amplifier()));
				}
				PotionBinding potion = new PotionBinding(definition, spec, POTION_HOLDERS[spec.slot()], List.copyOf(instances));
				potions[spec.slot()] = potion;
				potionsById.put(spec.id(), potion);
				bound.add(potion);
			}
		}
		binding = new Binding(effects, potions, Map.copyOf(effectsById), Map.copyOf(potionsById), List.copyOf(bound));
		DynamicPotionBrewing.rebuild(bound);
	}

	private static @Nullable Holder<MobEffect> resolveEffect(Identifier id, Map<String, EffectBinding> effectsById) {
		if (LittleChemistry.MOD_ID.equals(id.getNamespace())) {
			EffectBinding effect = effectsById.get(id.getPath());
			if (effect != null) return effect.holder();
		}
		return BuiltInRegistries.MOB_EFFECT.get(id).map(holder -> (Holder<MobEffect>) holder).orElse(null);
	}

	public static DynamicEffects.@Nullable EffectBinding effectBinding(int slot) {
		return binding.effects[slot];
	}

	public static DynamicEffects.@Nullable PotionBinding potionBinding(int slot) {
		return binding.potions[slot];
	}

	public static DynamicEffects.@Nullable EffectBinding effectBinding(Holder<MobEffect> holder) {
		return holder.value() instanceof DynamicMobEffect effect ? binding.effects[effect.slot()] : null;
	}

	public static DynamicEffects.@Nullable PotionBinding potionBinding(Holder<Potion> holder) {
		return holder.value() instanceof DynamicPotion potion ? binding.potions[potion.slot()] : null;
	}

	public static DynamicEffects.@Nullable EffectBinding effectBinding(String id) {
		return binding.effectsById.get(id);
	}

	public static DynamicEffects.@Nullable PotionBinding potionBinding(String id) {
		return binding.potionsById.get(id);
	}

	static List<PotionBinding> boundPotions() {
		return binding.boundPotions;
	}

	/** The carrier bound to an invented id, for registry lookups of {@code little_chemistry:<id>}. */
	public static Holder.@Nullable Reference<MobEffect> aliasEffect(String id) {
		EffectBinding effect = binding.effectsById.get(id);
		return effect == null ? null : (Holder.Reference<MobEffect>) effect.holder();
	}

	public static Holder.@Nullable Reference<Potion> aliasPotion(String id) {
		PotionBinding potion = binding.potionsById.get(id);
		return potion == null ? null : (Holder.Reference<Potion>) potion.holder();
	}

	// ---- API for generated behavior -------------------------------------------------------------------------------

	/** An invented effect ({@code id} or {@code little_chemistry:id}) or any registered effect by full id. */
	public static Optional<Holder<MobEffect>> effect(String id) {
		if (id == null || id.isBlank()) return Optional.empty();
		String value = id.strip();
		if (!value.contains(":")) {
			EffectBinding effect = binding.effectsById.get(value);
			return effect == null ? Optional.empty() : Optional.of(effect.holder());
		}
		Identifier parsed = Identifier.tryParse(value);
		return parsed == null ? Optional.empty() : Optional.ofNullable(resolveEffect(parsed, binding.effectsById));
	}

	/** A potion: an invented potion id or any registered potion by full id ({@code minecraft:swiftness}). */
	public static Optional<Holder<Potion>> potion(String id) {
		if (id == null || id.isBlank()) return Optional.empty();
		String value = id.strip();
		if (!value.contains(":")) value = LittleChemistry.MOD_ID + ":" + value;
		Identifier parsed = Identifier.tryParse(value);
		if (parsed == null) return Optional.empty();
		if (LittleChemistry.MOD_ID.equals(parsed.getNamespace())) {
			PotionBinding potion = binding.potionsById.get(parsed.getPath());
			if (potion != null) return Optional.of(potion.holder());
		}
		return BuiltInRegistries.POTION.get(parsed).map(holder -> (Holder<Potion>) holder);
	}

	/** A new effect instance, or null when the id names no effect. */
	public static @Nullable MobEffectInstance instance(String id, int durationTicks, int amplifier) {
		return effect(id).map(holder -> new MobEffectInstance(holder, durationTicks, amplifier)).orElse(null);
	}

	/**
	 * Applies an effect for {@code durationTicks} (-1 infinite) at {@code amplifier} (0 = level I) on the server, like a
	 * potion would; instant effects apply at once. Returns false when the id is unknown or the entity is immune.
	 */
	public static boolean apply(LivingEntity entity, String id, int durationTicks, int amplifier) {
		return apply(entity, id, durationTicks, amplifier, null);
	}

	public static boolean apply(LivingEntity entity, String id, int durationTicks, int amplifier, @Nullable Entity source) {
		if (!(entity.level() instanceof ServerLevel level)) return false;
		Holder<MobEffect> holder = effect(id).orElse(null);
		if (holder == null) return false;
		if (holder.value().isInstantaneous()) {
			holder.value().applyInstantaneousEffect(level, source, source, entity, amplifier, 1.0);
			return true;
		}
		return entity.addEffect(new MobEffectInstance(holder, durationTicks, amplifier), source);
	}

	public static boolean has(LivingEntity entity, String id) {
		return effect(id).map(entity::hasEffect).orElse(false);
	}

	/** The active amplifier, or -1 when the entity does not have the effect. */
	public static int amplifier(LivingEntity entity, String id) {
		MobEffectInstance instance = effect(id).map(entity::getEffect).orElse(null);
		return instance == null ? -1 : instance.getAmplifier();
	}

	/** Remaining ticks (-1 infinite), or 0 when absent. */
	public static int duration(LivingEntity entity, String id) {
		MobEffectInstance instance = effect(id).map(entity::getEffect).orElse(null);
		return instance == null ? 0 : instance.getDuration();
	}

	public static boolean remove(LivingEntity entity, String id) {
		return effect(id).map(entity::removeEffect).orElse(false);
	}

	/** A drinkable, splash, or lingering bottle or tipped arrow ({@code Items.POTION} etc.) of a potion, or empty. */
	public static ItemStack potionStack(String id, Item container) {
		return potion(id).map(holder -> PotionContents.createItemStack(container, holder)).orElse(ItemStack.EMPTY);
	}

	public static ItemStack potionStack(String id) {
		return potionStack(id, Items.POTION);
	}

	/** Effects the stack would give (potions, tipped arrows), or an empty list. */
	public static List<MobEffectInstance> potionEffects(ItemStack stack) {
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		if (contents == null) return List.of();
		List<MobEffectInstance> result = new ArrayList<>();
		contents.getAllEffects().forEach(result::add);
		return result;
	}

	// ---- Deletion ---------------------------------------------------------------------------------------------------

	/** Removes effects whose carrier is no longer bound from every loaded living entity. Server thread. */
	public static void purgeUnbound(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof LivingEntity living) purgeUnbound(living);
			}
		}
	}

	public static void purgeUnbound(LivingEntity entity) {
		if (entity.getActiveEffectsMap().isEmpty()) return;
		List<Holder<MobEffect>> stale = new ArrayList<>();
		for (Holder<MobEffect> holder : entity.getActiveEffectsMap().keySet()) {
			if (holder.value() instanceof DynamicMobEffect effect && effectBinding(effect.slot()) == null) stale.add(holder);
		}
		for (Holder<MobEffect> holder : stale) entity.removeEffect(holder);
	}
}
