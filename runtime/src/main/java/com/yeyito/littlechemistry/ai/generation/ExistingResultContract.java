package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/existing.md}: a recipe whose result is an item that already exists. */
final class ExistingResultContract {
	static final String PATH = "reference/contracts/existing.md";

	private static final String TEXT = """
			# Existing result

			A recipe does not have to invent something new. When the natural result of the ingredients and process is an
			item that already exists, give that item: a grinder turning bones into powder gives `minecraft:bone_meal`, not a
			new "Ground Bone Dust"; a press squeezing sugar cane can give `minecraft:sugar`; a kiln firing clay gives
			`minecraft:brick`. Inventing a near-copy of an existing item splits the world's economy and confuses players.
			The same item may come from many recipes and many stations. Invent new content only when nothing existing is
			the natural answer.

			Write `.littlechemistry/result.json` as
			```json
			{"kind":"existing","id":"minecraft:bone_meal","outputCount":2}
			```
			plus the fields the request needs for any accepted result: `"ingredientUses":{...}` for ordinary crafting and
			`"recipeData":{...}` (matching the workstation's schema) in a workstation. `id` is any registered item id
			(vanilla or another mod) or a generated content name of this world (the directory names under `existing/`,
			e.g. `copper_dust` or `little_chemistry:copper_dust`). `reference/ITEMS.txt` lists every id with its name;
			grep it (`grep -i bone reference/ITEMS.txt`) and read `existing/` for what an invention is.

			Count: choose the natural yield (1-64, within the item's stack size and the station's output slot). A recipe
			may give back an item it uses (repairing a tool, three logs made into one) but never more of it than one craft
			consumes; a kept tool or catalyst can never be the result.

			When the request lists `familyRecipes`, this station shares recipes with related stations (an upgrade of a
			stone mortar is a family member of the mortar). Keep the family consistent: when a family recipe already turns
			the same ingredients into something, give that same result (with an `existing` result) unless this station's
			process genuinely changes what comes out; you may scale the yield to the station.

			Optionally add `"alternates"` for other inputs that should make the same item (`alternates.md`).

			No source is written. Call `verify` right away; it checks the id, count, and fields and finishes the job.
			""";

	private ExistingResultContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT);
	}
}
