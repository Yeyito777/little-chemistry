package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicAlchemySlots;
import com.yeyito.littlechemistry.content.DynamicBrewingRecipe;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicEffectAttribute;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicFoodEffect;
import com.yeyito.littlechemistry.content.DynamicParticleDefinition;
import com.yeyito.littlechemistry.content.DynamicPotionEffect;
import com.yeyito.littlechemistry.content.DynamicPotionSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** {@code verify}'s checks for invented effects and potions, with every problem reported together. */
final class AlchemyVerification {
	private static final int MIN_ICON_PIXELS = 16;

	private AlchemyVerification() {
	}

	static void validate(String identifier, GeneratedContentSpec generated, String behaviorSource) {
		DynamicContentManager manager = DynamicContentManager.active();
		Collection<DynamicContentDefinition> catalog = manager == null ? List.of() : manager.definitions();
		List<String> problems = validate(identifier, generated, behaviorSource, catalog);
		if (manager != null && generated.alchemy() != null) {
			problems.addAll(validateSlots(manager, generated.alchemy()));
			MinecraftServer server = manager.server();
			if (server != null) {
				java.util.function.Supplier<List<String>> check = () -> validateVanillaConflicts(server, generated.alchemy());
				problems.addAll(server.isSameThread() ? check.get() : server.submit(check).join());
			}
		}
		if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("\n", problems));
	}

	/** Checks that need no running server: references resolve against this content, the catalog, and registries. */
	static List<String> validate(String identifier, GeneratedContentSpec generated, String behaviorSource,
			Collection<DynamicContentDefinition> catalog) {
		List<String> problems = new ArrayList<>();
		DynamicAlchemy alchemy = generated.alchemy();
		boolean effectCallbacks = false;
		for (DynamicBehaviorCapability capability : DynamicBehaviorSource.capabilities(behaviorSource)) {
			if (capability.name().startsWith("EFFECT_")) effectCallbacks = true;
		}
		if (effectCallbacks && (alchemy == null || alchemy.effects().isEmpty())) {
			problems.add("Effect callbacks (EffectTickBehavior, EffectHurtBehavior, ...) run for this content's own "
					+ "invented effects; define one with GeneratedContentBuilder.effect(...) or drop the callbacks");
		}
		Set<String> catalogEffects = new HashSet<>();
		Set<String> catalogPotions = new HashSet<>();
		Set<String> catalogContent = new HashSet<>();
		for (DynamicContentDefinition definition : catalog) {
			if (definition.name().equals(identifier)) continue; // Replaced by this result.
			catalogContent.add(definition.name());
			if (definition.alchemy() == null) continue;
			definition.alchemy().effects().forEach(effect -> catalogEffects.add(effect.id()));
			definition.alchemy().potions().forEach(potion -> catalogPotions.add(potion.id()));
		}
		Set<String> ownEffects = new HashSet<>();
		Set<String> ownPotions = new HashSet<>();
		if (alchemy != null) {
			alchemy.effects().forEach(effect -> ownEffects.add(effect.id()));
			alchemy.potions().forEach(potion -> ownPotions.add(potion.id()));
			Set<String> particles = new HashSet<>();
			for (DynamicParticleDefinition particle : generated.customParticles()) particles.add(particle.id());
			for (DynamicEffectSpec effect : alchemy.effects()) {
				String subject = "Effect '" + effect.id() + "': ";
				if (catalogEffects.contains(effect.id())) {
					problems.add(subject + "another content already defines an effect with this id; choose a new id or "
							+ "use the existing little_chemistry:" + effect.id());
				}
				int visible = 0;
				for (int pixel : effect.iconPixels()) if (pixel >>> 24 >= 128) visible++;
				if (visible < MIN_ICON_PIXELS) {
					problems.add(subject + "the icon has only " + visible + " visible pixels; draw a bold symbol that "
							+ "reads at 18x18");
				}
				for (DynamicEffectAttribute attribute : effect.attributes()) {
					try {
						attribute.requireRegistered();
					} catch (IllegalArgumentException invalid) {
						problems.add(subject + invalid.getMessage());
					}
				}
				if (effect.particle() != null && effect.particle().startsWith("custom:")
						&& !particles.contains(effect.particle().substring(7))) {
					problems.add(subject + "particle " + effect.particle() + " is not one of this content's particles");
				}
			}
			Set<String> recipeKeys = new HashSet<>();
			for (DynamicPotionSpec potion : alchemy.potions()) {
				String subject = "Potion '" + potion.id() + "': ";
				if (catalogPotions.contains(potion.id())) {
					problems.add(subject + "another content already defines a potion with this id");
				}
				for (DynamicPotionEffect effect : potion.effects()) {
					Identifier id = effect.effectId();
					if (Engine.NAMESPACE.equals(id.getNamespace())) {
						if (!ownEffects.contains(id.getPath()) && !catalogEffects.contains(id.getPath())) {
							problems.add(subject + "effect " + id + " is neither defined here nor by existing content");
						}
					} else if (BuiltInRegistries.MOB_EFFECT.get(id).isEmpty()) {
						problems.add(subject + "unknown status effect " + id);
					}
				}
				for (DynamicBrewingRecipe recipe : potion.recipes()) {
					Identifier base = recipe.baseId();
					if (Engine.NAMESPACE.equals(base.getNamespace())) {
						if (!ownPotions.contains(base.getPath()) && !catalogPotions.contains(base.getPath())) {
							problems.add(subject + "brewing base " + base + " is neither a potion defined here nor an "
									+ "existing invented potion");
						}
					} else if (BuiltInRegistries.POTION.get(base).isEmpty()) {
						problems.add(subject + "unknown base potion " + base + " (vanilla bases: minecraft:awkward, "
								+ "minecraft:water, minecraft:mundane, minecraft:thick, or any vanilla potion)");
					}
					Identifier reagent = recipe.reagentId();
					if (Engine.NAMESPACE.equals(reagent.getNamespace())) {
						if (!reagent.getPath().equals(identifier) && !catalogContent.contains(reagent.getPath())) {
							problems.add(subject + "reagent " + reagent + " is neither this content (" + identifier
									+ ") nor existing generated content");
						}
					} else {
						Item item = BuiltInRegistries.ITEM.getValue(reagent);
						if (item == null || item == Items.AIR || !BuiltInRegistries.ITEM.containsKey(reagent)) {
							problems.add(subject + "unknown reagent item " + reagent);
						}
					}
					if (!recipeKeys.add(recipe.base() + "+" + recipe.reagent())) {
						problems.add(subject + recipe.base() + " + " + recipe.reagent() + " already brews another potion here");
					}
				}
			}
			for (DynamicContentDefinition definition : catalog) {
				if (definition.name().equals(identifier) || definition.alchemy() == null) continue;
				for (DynamicPotionSpec potion : definition.alchemy().potions()) {
					for (DynamicBrewingRecipe recipe : potion.recipes()) {
						if (recipeKeys.contains(recipe.base() + "+" + recipe.reagent())) {
							problems.add("Brewing " + recipe.base() + " + " + recipe.reagent() + " already makes "
									+ "little_chemistry:" + potion.id() + "; use another reagent or base");
						}
					}
				}
			}
		}
		if (generated.item() != null && generated.item().food() != null) {
			for (DynamicFoodEffect food : generated.item().food().effects()) {
				Identifier id = food.effect();
				if (Engine.NAMESPACE.equals(id.getNamespace()) && !ownEffects.contains(id.getPath())
						&& !catalogEffects.contains(id.getPath())) {
					problems.add("Food effect " + id + " is neither an effect defined here nor an existing invented effect");
				}
			}
		}
		problems.addAll(com.yeyito.littlechemistry.modifier.ModifierVerification.validate(identifier, alchemy,
				behaviorSource, catalog));
		return problems;
	}

	private static List<String> validateSlots(DynamicContentManager manager, DynamicAlchemy alchemy) {
		List<String> problems = new ArrayList<>();
		if (alchemy.effects().size() > manager.freeAlchemySlots(DynamicAlchemySlots.Pool.EFFECT)) {
			problems.add("This world has no room for " + alchemy.effects().size() + " more invented effects (of "
					+ DynamicEffectSpec.SLOTS + "); reuse existing ones");
		}
		if (alchemy.potions().size() > manager.freeAlchemySlots(DynamicAlchemySlots.Pool.POTION)) {
			problems.add("This world has no room for " + alchemy.potions().size() + " more invented potions (of "
					+ DynamicPotionSpec.SLOTS + ")");
		}
		return problems;
	}

	/** A recipe vanilla (or a data pack) already brews would never run: vanilla recipes win. */
	private static List<String> validateVanillaConflicts(MinecraftServer server, DynamicAlchemy alchemy) {
		List<String> problems = new ArrayList<>();
		if (server == null || server.overworld() == null) return problems;
		for (DynamicPotionSpec potion : alchemy.potions()) {
			for (DynamicBrewingRecipe recipe : potion.recipes()) {
				Identifier base = recipe.baseId();
				if (Engine.NAMESPACE.equals(base.getNamespace())) continue;
				var baseHolder = BuiltInRegistries.POTION.get(base).orElse(null);
				Item reagentItem = BuiltInRegistries.ITEM.getValue(recipe.reagentId());
				if (baseHolder == null || reagentItem == null || Engine.NAMESPACE.equals(recipe.reagentId().getNamespace())) {
					continue;
				}
				ItemStack bottle = PotionContents.createItemStack(Items.POTION, baseHolder);
				var existing = server.getRecipeManager().getRecipeFor(RecipeType.BREWING,
						new BrewingInput(bottle, new ItemStack(reagentItem)), server.overworld());
				if (existing.isPresent()) {
					ItemStack result = existing.get().value().assemble(new BrewingInput(bottle, new ItemStack(reagentItem)));
					problems.add("Potion '" + potion.id() + "': " + base + " + " + recipe.reagentId() + " already brews "
							+ result.getHoverName().getString() + " in vanilla; vanilla recipes win, so pick another reagent");
				}
			}
		}
		return problems;
	}
}
