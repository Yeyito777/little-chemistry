package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.List;

/**
 * An invented potion type. It is a real vanilla potion (bound to one of a fixed pool of registered potion carriers;
 * {@code slot} is the engine's), so drinkable, splash, and lingering bottles and tipped arrows all exist for it,
 * gunpowder and dragon's breath convert it like any potion, and its colour is vanilla's blend of its effects' colours
 * unless {@code color} (0xRRGGBB, -1 for the blend) overrides it. {@code displayName} is the bare name: bottles read
 * "Potion of X", "Splash Potion of X", "Lingering Potion of X", and arrows "Arrow of X". Longer and stronger versions are
 * separate potions with the same name, brewed from this one (e.g. with redstone or glowstone).
 */
public record DynamicPotionSpec(
		String id,
		String displayName,
		List<DynamicPotionEffect> effects,
		int color,
		List<DynamicBrewingRecipe> recipes,
		int slot
) {
	public static final int SLOTS = 128;
	public static final int MAX_EFFECTS = 6;
	public static final int MAX_RECIPES = 8;

	public DynamicPotionSpec {
		DynamicEffectSpec.requireId(id, "Potion");
		displayName = DynamicEffectSpec.requireName(displayName, "Potion");
		effects = effects == null ? List.of() : List.copyOf(effects);
		if (effects.isEmpty() || effects.size() > MAX_EFFECTS) {
			throw new IllegalArgumentException("Potion '" + id + "' needs 1-" + MAX_EFFECTS + " effects");
		}
		if (color < -1 || color > 0xFFFFFF) throw new IllegalArgumentException("Potion colour must be 0xRRGGBB or -1");
		recipes = recipes == null ? List.of() : List.copyOf(recipes);
		if (recipes.size() > MAX_RECIPES) {
			throw new IllegalArgumentException("Potion '" + id + "' may declare at most " + MAX_RECIPES + " brewing recipes");
		}
		for (DynamicBrewingRecipe recipe : recipes) {
			if (recipe.base().equals("little_chemistry:" + id)) {
				throw new IllegalArgumentException("Potion '" + id + "' cannot be brewed from itself");
			}
		}
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Potion slot out of range");
	}

	/** A potion giving {@code effects}, coloured by them, with no recipes yet. */
	public static DynamicPotionSpec of(String id, String displayName, DynamicPotionEffect... effects) {
		return new DynamicPotionSpec(id, displayName, List.of(effects), -1, List.of(), -1);
	}

	/** Adds a brewing recipe: a bottle of {@code base} + {@code reagent} brews this potion. */
	public DynamicPotionSpec brewedFrom(String base, String reagent) {
		List<DynamicBrewingRecipe> next = new ArrayList<>(recipes);
		next.add(new DynamicBrewingRecipe(base, reagent));
		return new DynamicPotionSpec(id, displayName, effects, color, next, slot);
	}

	public DynamicPotionSpec withColor(int rgb) {
		return new DynamicPotionSpec(id, displayName, effects, rgb, recipes, slot);
	}

	public DynamicPotionSpec withSlot(int value) {
		return new DynamicPotionSpec(id, displayName, effects, color, recipes, value);
	}
}
