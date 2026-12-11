package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The invented status effects, potion types, and modifiers one content definition owns; they exist while it does.
 * Modifiers need no carrier slots: they are data bound by id ({@code ModifierRegistry}).
 */
public record DynamicAlchemy(List<DynamicEffectSpec> effects, List<DynamicPotionSpec> potions,
		List<com.yeyito.littlechemistry.modifier.DynamicModifierSpec> modifiers) {
	public static final int MAX_EFFECTS = 4;
	public static final int MAX_POTIONS = 8;
	public static final int MAX_MODIFIERS = 4;
	public static final DynamicAlchemy NONE = new DynamicAlchemy(List.of(), List.of(), List.of());

	/** Compatibility constructor for alchemy without modifiers. */
	public DynamicAlchemy(List<DynamicEffectSpec> effects, List<DynamicPotionSpec> potions) {
		this(effects, potions, List.of());
	}

	public DynamicAlchemy {
		effects = effects == null ? List.of() : List.copyOf(effects);
		potions = potions == null ? List.of() : List.copyOf(potions);
		modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
		if (modifiers.size() > MAX_MODIFIERS) {
			throw new IllegalArgumentException("Content may define at most " + MAX_MODIFIERS + " modifiers");
		}
		Set<String> modifierIds = new HashSet<>();
		for (com.yeyito.littlechemistry.modifier.DynamicModifierSpec modifier : modifiers) {
			if (!modifierIds.add(modifier.id())) {
				throw new IllegalArgumentException("Two modifiers share the id '" + modifier.id() + "'");
			}
		}
		if (effects.size() > MAX_EFFECTS) throw new IllegalArgumentException("Content may define at most " + MAX_EFFECTS + " effects");
		if (potions.size() > MAX_POTIONS) throw new IllegalArgumentException("Content may define at most " + MAX_POTIONS + " potions");
		Set<String> ids = new HashSet<>();
		for (DynamicEffectSpec effect : effects) {
			if (!ids.add(effect.id())) throw new IllegalArgumentException("Two effects share the id '" + effect.id() + "'");
		}
		ids.clear();
		for (DynamicPotionSpec potion : potions) {
			if (!ids.add(potion.id())) throw new IllegalArgumentException("Two potions share the id '" + potion.id() + "'");
		}
	}

	public boolean isEmpty() {
		return effects.isEmpty() && potions.isEmpty() && modifiers.isEmpty();
	}

	public DynamicAlchemy withEffect(DynamicEffectSpec effect) {
		List<DynamicEffectSpec> next = new ArrayList<>(effects);
		next.add(effect);
		return new DynamicAlchemy(next, potions, modifiers);
	}

	public DynamicAlchemy withPotion(DynamicPotionSpec potion) {
		List<DynamicPotionSpec> next = new ArrayList<>(potions);
		next.add(potion);
		return new DynamicAlchemy(effects, next, modifiers);
	}

	public DynamicAlchemy withModifier(com.yeyito.littlechemistry.modifier.DynamicModifierSpec modifier) {
		List<com.yeyito.littlechemistry.modifier.DynamicModifierSpec> next = new ArrayList<>(modifiers);
		next.add(modifier);
		return new DynamicAlchemy(effects, potions, next);
	}

	public com.yeyito.littlechemistry.modifier.DynamicModifierSpec modifier(String id) {
		for (com.yeyito.littlechemistry.modifier.DynamicModifierSpec modifier : modifiers) {
			if (modifier.id().equals(id)) return modifier;
		}
		return null;
	}

	public DynamicEffectSpec effect(String id) {
		for (DynamicEffectSpec effect : effects) if (effect.id().equals(id)) return effect;
		return null;
	}

	public DynamicPotionSpec potion(String id) {
		for (DynamicPotionSpec potion : potions) if (potion.id().equals(id)) return potion;
		return null;
	}

	/** Every effect and potion bound to a carrier slot. */
	public boolean bound() {
		for (DynamicEffectSpec effect : effects) if (effect.slot() < 0) return false;
		for (DynamicPotionSpec potion : potions) if (potion.slot() < 0) return false;
		return true;
	}

	public DynamicAlchemy withSlots(List<Integer> effectSlots, List<Integer> potionSlots) {
		List<DynamicEffectSpec> nextEffects = new ArrayList<>();
		for (int index = 0; index < effects.size(); index++) nextEffects.add(effects.get(index).withSlot(effectSlots.get(index)));
		List<DynamicPotionSpec> nextPotions = new ArrayList<>();
		for (int index = 0; index < potions.size(); index++) nextPotions.add(potions.get(index).withSlot(potionSlots.get(index)));
		return new DynamicAlchemy(nextEffects, nextPotions, modifiers);
	}
}
