package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.crafting.RecipeAlternates;

/** {@code reference/contracts/alternates.md}: other inputs that make the same result as the recipe being written. */
final class AlternatesContract {
	static final String PATH = RecipeAlternates.CONTRACT_PATH;

	private static final String TEXT = """
			# Alternate recipes (optional)

			A crafting or workstation recipe result may list other input sets that make the same result, so players are
			not stuck on one exact material: the same pattern in other woods, stones or metals, or an ingredient that is
			equivalent here (spruce planks for oak, a copper nugget for an iron one when the metal does not change what the
			result is). Add them only where a player would reasonably expect the variant to work; most recipes need none.
			Never add an alternate whose different material would naturally make a different thing.

			Add `"alternates":[...]` to `.littlechemistry/result.json` (any accepted result, `existing` too), at most %d
			entries expanding to at most %d recipes. Each entry is one of:

			- Variants of some slots: `{"slots":[0,1,2],"variants":["#minecraft:planks"]}` (crafting: 0-based grid indexes
			  as in the request; every listed slot takes the same variant) or `{"slot":"material","variants":["minecraft:spruce_log",
			  "minecraft:birch_log"]}` (workstation: a filled input slot id). Variants are item ids or `#` item tags.
			- Crafting, a whole grid: `{"width":3,"height":1,"grid":["minecraft:cobblestone",null,"minecraft:stone"]}`.
			- Workstation, several slots at once: `{"inputs":{"material":"minecraft:deepslate","additive":"minecraft:water_bucket"}}`.

			Each may set its own `"outputCount"` when the yield naturally differs; otherwise the result's count is used.
			Everything else stays as in the original: crafting keeps `ingredientUses` when the layout is unchanged (a new
			layout uses each item's default), and a workstation alternate keeps the counts, uses and `recipeData`.

			Inputs that already make something (a vanilla recipe, or a cached recipe for another result) keep it: `verify`
			reports such alternates as dropped and you need not change anything. An alternate may not give back more of an
			ingredient than it consumes. Alternates are cached like the original, shown in the recipe viewer under the
			result, and removed with it.
			""".formatted(RecipeAlternates.MAX_DECLARED, RecipeAlternates.MAX_RECIPES);

	private AlternatesContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT);
	}
}
