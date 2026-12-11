package com.yeyito.littlechemistry.realism;

import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Answers "this grid is a known recipe, short only of tools" for the judge and crafting UI: e.g. a wooden pickaxe
 * pattern without a knife names the wooden pickaxe and "a knife", so no AI request is spent on a vanilla item.
 */
public final class ToolRequirements {
	/** Player words for each tool role, most specific first. */
	private static final Map<TagKey<Item>, String> ROLE_WORDS = new LinkedHashMap<>();

	static {
		ROLE_WORDS.put(HandTools.SMITHING_HAMMERS, "an iron hammer");
		ROLE_WORDS.put(HandTools.KNIVES, "a knife");
		ROLE_WORDS.put(HandTools.SAWS, "a saw");
		ROLE_WORDS.put(HandTools.HAMMERS, "a hammer or mallet");
		ROLE_WORDS.put(HandTools.CHISELS, "a chisel");
		ROLE_WORDS.put(HandTools.FILES, "a file");
		ROLE_WORDS.put(HandTools.WRENCHES, "a wrench");
		ROLE_WORDS.put(HandTools.DRILLS, "a hand drill");
	}

	private ToolRequirements() {
	}

	/** A recipe the grid nearly matches: its result and the tools it still needs, in player words. */
	public record Missing(ItemStack result, List<String> tools) {
		public String sentence() {
			return result.getHoverName().getString() + " needs " + String.join(" and ", tools)
					+ " in the grid (tools are worn a little, not used up).";
		}
	}

	/** The tooled recipe this grid matches except for some tools, if any (the one missing the fewest). */
	public static Optional<Missing> missingTools(MinecraftServer server, CraftingInput input) {
		if (input.isEmpty()) return Optional.empty();
		Missing best = null;
		int bestCount = Integer.MAX_VALUE;
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			if (!(holder.value() instanceof TooledShapedRecipe recipe)) continue;
			List<Ingredient> missing = recipe.missingTools(input);
			if (missing.isEmpty() || missing.size() >= bestCount) continue;
			bestCount = missing.size();
			best = new Missing(recipe.output().create(), missing.stream().map(ToolRequirements::words).toList());
		}
		return Optional.ofNullable(best);
	}

	/** "a saw", "a knife", ... for a tool ingredient; the item's name when it is not a role tag. */
	public static String words(Ingredient ingredient) {
		List<Holder<Item>> items = ingredient.items().toList();
		for (Map.Entry<TagKey<Item>, String> role : ROLE_WORDS.entrySet()) {
			if (!items.isEmpty() && items.stream().allMatch(item -> item.is(role.getKey()))) return role.getValue();
		}
		return items.isEmpty() ? "a tool" : new ItemStack(items.getFirst()).getHoverName().getString();
	}
}
