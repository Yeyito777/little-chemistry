package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The invented status effects and potion types one content definition owns; they exist while it does. */
public record DynamicAlchemy(List<DynamicEffectSpec> effects, List<DynamicPotionSpec> potions) {
	public static final int MAX_EFFECTS = 4;
	public static final int MAX_POTIONS = 8;
	public static final DynamicAlchemy NONE = new DynamicAlchemy(List.of(), List.of());

	public DynamicAlchemy {
		effects = effects == null ? List.of() : List.copyOf(effects);
		potions = potions == null ? List.of() : List.copyOf(potions);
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
		return effects.isEmpty() && potions.isEmpty();
	}

	public DynamicAlchemy withEffect(DynamicEffectSpec effect) {
		List<DynamicEffectSpec> next = new ArrayList<>(effects);
		next.add(effect);
		return new DynamicAlchemy(next, potions);
	}

	public DynamicAlchemy withPotion(DynamicPotionSpec potion) {
		List<DynamicPotionSpec> next = new ArrayList<>(potions);
		next.add(potion);
		return new DynamicAlchemy(effects, next);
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
		return new DynamicAlchemy(nextEffects, nextPotions);
	}
}
