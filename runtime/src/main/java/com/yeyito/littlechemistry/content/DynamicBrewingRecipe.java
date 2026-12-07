package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;

/**
 * A brewing-stand recipe for a generated potion: a bottle of {@code base} plus the {@code reagent} in the top slot
 * brews into the potion that declares it. {@code base} is a potion id: vanilla by full id ({@code minecraft:awkward},
 * {@code minecraft:water}, {@code minecraft:mundane}, {@code minecraft:thick}, {@code minecraft:swiftness}) or a
 * generated potion's id (bare or {@code little_chemistry:<id>}). {@code reagent} is an item id ({@code minecraft:redstone})
 * or a generated content's name ({@code little_chemistry:<name>}, e.g. this content itself). The recipe works for
 * drinkable, splash, and lingering bottles alike, like vanilla's.
 */
public record DynamicBrewingRecipe(String base, String reagent) {
	public DynamicBrewingRecipe {
		base = DynamicPotionEffect.normalize(base);
		if (reagent == null || reagent.isBlank()) throw new IllegalArgumentException("Brewing recipe needs a reagent");
		reagent = reagent.strip();
		if (!reagent.contains(":")) reagent = "little_chemistry:" + reagent;
		if (Identifier.tryParse(reagent) == null) {
			String hint = "";
			if (reagent.startsWith("little_chemistry:")) {
				try {
					hint = "; generated content is named by its identifier, e.g. little_chemistry:"
							+ DynamicContentManager.normalizeIdentifier(reagent.substring("little_chemistry:".length()));
				} catch (IllegalArgumentException ignored) {
					// No letters or digits: the plain message is enough.
				}
			}
			throw new IllegalArgumentException("Invalid reagent id: " + reagent + hint);
		}
	}

	public Identifier baseId() {
		return Identifier.parse(base);
	}

	public Identifier reagentId() {
		return Identifier.parse(reagent);
	}
}
