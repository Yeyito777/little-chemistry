package com.yeyito.littlechemistry.realism;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Realism start (see REALISM.md): hand tools, recipes that need them ({@code little_chemistry:tooled_shaped}), and
 * vanilla recipes re-done as data under {@code data/minecraft/recipe} and {@code data/little_chemistry/recipe/realism}.
 * Requirements that name things not invented yet are goals in {@code data/little_chemistry/craft_goals/realism.json}.
 */
public final class Realism {
	private Realism() {
	}

	public static void register() {
		HandTools.register();
		LooseStones.register();
		com.yeyito.littlechemistry.crafting.CraftJudgeFlow.preCheck(ToolRequirements::refusal);
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LittleChemistry.id("tooled_shaped"),
				TooledShapedRecipe.SERIALIZER);
		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LittleChemistry.id("gated"), GatedRecipe.SERIALIZER);
	}
}
