package com.yeyito.littlechemistry.effect;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBrewingRecipe;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.PotionIngredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Brewing-stand recipes of invented potions. Each declared recipe (bottle of base + reagent) works for drinkable,
 * splash, and lingering bottles, and every invented potion converts like vanilla's (gunpowder makes a splash potion,
 * dragon's breath a lingering one). One shared native {@link BrewingRecipe} answers the brewing stand's recipe lookup,
 * so brewing time, fuel, hoppers, and the result slots are vanilla's.
 */
public final class DynamicPotionBrewing {
	private static final ResourceKey<Recipe<?>> KEY = ResourceKey.create(Registries.RECIPE,
			LittleChemistry.id("invented_potion_brewing"));
	private static final RecipeHolder<BrewingRecipe> HOLDER = new RecipeHolder<>(KEY, new Brewing());
	/** Recipes by reagent key: an item id, or {@code little_chemistry:<content>} for generated content. */
	private static volatile Map<String, List<Entry>> byReagent = Map.of();

	private record Entry(Identifier base, Holder<Potion> result) {
	}

	private DynamicPotionBrewing() {
	}

	static void rebuild(List<DynamicEffects.PotionBinding> potions) {
		Map<String, List<Entry>> next = new HashMap<>();
		for (DynamicEffects.PotionBinding potion : potions) {
			for (DynamicBrewingRecipe recipe : potion.spec().recipes()) {
				next.computeIfAbsent(recipe.reagent(), ignored -> new ArrayList<>())
						.add(new Entry(recipe.baseId(), potion.holder()));
			}
		}
		next.replaceAll((key, entries) -> List.copyOf(entries));
		byReagent = Map.copyOf(next);
	}

	/** The brewed result of one bottle with this reagent, or null when no invented recipe applies. */
	public static @Nullable ItemStack brew(ItemStack bottle, ItemStack reagent) {
		if (bottle.isEmpty() || reagent.isEmpty()) return null;
		Item container = bottle.getItem();
		if (container != Items.POTION && container != Items.SPLASH_POTION && container != Items.LINGERING_POTION) return null;
		PotionContents contents = bottle.get(DataComponents.POTION_CONTENTS);
		if (contents == null || !contents.isPotionWithoutCustomEffects()) return null;
		Holder<Potion> base = contents.potion().orElseThrow();
		if (DynamicEffects.potionBinding(base) != null) {
			if (container == Items.POTION && reagent.is(Items.GUNPOWDER)) {
				return PotionContents.createItemStack(Items.SPLASH_POTION, base);
			}
			if (container == Items.SPLASH_POTION && reagent.is(Items.DRAGON_BREATH)) {
				return PotionContents.createItemStack(Items.LINGERING_POTION, base);
			}
		}
		Map<String, List<Entry>> recipes = byReagent;
		if (recipes.isEmpty()) return null;
		List<Entry> candidates = recipes.get(reagentKey(reagent));
		if (candidates == null) return null;
		for (Entry entry : candidates) {
			if (DynamicEffects.potionBinding(entry.result()) == null) continue;
			if (matchesBase(entry.base(), base)) return PotionContents.createItemStack(container, entry.result());
		}
		return null;
	}

	/** Whether the stack is the reagent of any invented recipe or conversion (hoppers may insert it). */
	public static boolean isReagent(ItemStack stack) {
		if (stack.isEmpty()) return false;
		return byReagent.containsKey(reagentKey(stack));
	}

	public static Optional<RecipeHolder<BrewingRecipe>> find(BrewingInput input) {
		return brew(input.input(), input.reagent()) == null ? Optional.empty() : Optional.of(HOLDER);
	}

	private static String reagentKey(ItemStack stack) {
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) return LittleChemistry.MOD_ID + ":" + definition.name();
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static boolean matchesBase(Identifier id, Holder<Potion> base) {
		if (LittleChemistry.MOD_ID.equals(id.getNamespace())) {
			DynamicEffects.PotionBinding potion = DynamicEffects.potionBinding(id.getPath());
			if (potion != null) return potion.holder().value() == base.value();
		}
		return base.is(id);
	}

	/** One native brewing recipe whose match and result are computed from the input. */
	private static final class Brewing extends BrewingRecipe {
		Brewing() {
			super(PotionIngredient.of(Items.POTION), PotionIngredient.of(Items.BARRIER), new ItemStackTemplate(Items.BARRIER));
		}

		@Override
		public boolean matches(BrewingInput input) {
			return brew(input.input(), input.reagent()) != null;
		}

		@Override
		public ItemStack assemble(BrewingInput input) {
			ItemStack result = brew(input.input(), input.reagent());
			return result == null ? input.input().copy() : result;
		}
	}
}
