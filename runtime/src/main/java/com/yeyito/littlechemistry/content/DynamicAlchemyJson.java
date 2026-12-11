package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Catalog encoding of invented effects and potions (format 30). */
public final class DynamicAlchemyJson {
	private DynamicAlchemyJson() {
	}

	public static JsonObject encode(DynamicAlchemy alchemy) {
		JsonObject encoded = new JsonObject();
		JsonArray effects = new JsonArray();
		for (DynamicEffectSpec effect : alchemy.effects()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", effect.id());
			value.addProperty("slot", effect.slot());
			value.addProperty("displayName", effect.displayName());
			value.addProperty("category", effect.category().serializedName());
			value.addProperty("color", String.format(Locale.ROOT, "%06X", effect.color()));
			value.add("icon", DynamicContentJson.encodeTexture(effect.icon()));
			if (effect.particle() != null) value.addProperty("particle", effect.particle());
			JsonArray attributes = new JsonArray();
			for (DynamicEffectAttribute attribute : effect.attributes()) {
				JsonObject modifier = new JsonObject();
				modifier.addProperty("attribute", attribute.attribute());
				modifier.addProperty("amount", attribute.amount());
				modifier.addProperty("operation", attribute.operation());
				attributes.add(modifier);
			}
			value.add("attributes", attributes);
			value.addProperty("tickInterval", effect.tickInterval());
			value.addProperty("pulse", effect.pulse());
			value.addProperty("lethal", effect.lethal());
			value.addProperty("instant", effect.instant());
			if (!effect.rules().isEmpty()) {
				JsonObject rules = new JsonObject();
				com.yeyito.littlechemistry.modifier.ModifierJson.encodeRules(effect.rules(), rules);
				value.add("rules", rules);
			}
			effects.add(value);
		}
		encoded.add("effects", effects);
		JsonArray potions = new JsonArray();
		for (DynamicPotionSpec potion : alchemy.potions()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", potion.id());
			value.addProperty("slot", potion.slot());
			value.addProperty("displayName", potion.displayName());
			value.addProperty("color", potion.color() < 0 ? "" : String.format(Locale.ROOT, "%06X", potion.color()));
			JsonArray potionEffects = new JsonArray();
			for (DynamicPotionEffect effect : potion.effects()) {
				JsonObject entry = new JsonObject();
				entry.addProperty("effect", effect.effect());
				entry.addProperty("duration", effect.durationTicks());
				entry.addProperty("amplifier", effect.amplifier());
				potionEffects.add(entry);
			}
			value.add("effects", potionEffects);
			JsonArray recipes = new JsonArray();
			for (DynamicBrewingRecipe recipe : potion.recipes()) {
				JsonObject entry = new JsonObject();
				entry.addProperty("base", recipe.base());
				entry.addProperty("reagent", recipe.reagent());
				recipes.add(entry);
			}
			value.add("recipes", recipes);
			potions.add(value);
		}
		encoded.add("potions", potions);
		if (!alchemy.modifiers().isEmpty()) {
			JsonArray modifiers = new JsonArray();
			for (com.yeyito.littlechemistry.modifier.DynamicModifierSpec modifier : alchemy.modifiers()) {
				modifiers.add(com.yeyito.littlechemistry.modifier.ModifierJson.encode(modifier));
			}
			encoded.add("modifiers", modifiers);
		}
		return encoded;
	}

	public static DynamicAlchemy decode(JsonObject encoded) {
		List<DynamicEffectSpec> effects = new ArrayList<>();
		if (encoded.has("effects")) {
			for (JsonElement element : encoded.getAsJsonArray("effects")) {
				JsonObject value = element.getAsJsonObject();
				List<DynamicEffectAttribute> attributes = new ArrayList<>();
				if (value.has("attributes")) {
					for (JsonElement modifier : value.getAsJsonArray("attributes")) {
						JsonObject entry = modifier.getAsJsonObject();
						attributes.add(new DynamicEffectAttribute(entry.get("attribute").getAsString(),
								entry.get("amount").getAsDouble(), entry.get("operation").getAsString()));
					}
				}
				effects.add(new DynamicEffectSpec(
						value.get("id").getAsString(),
						value.get("displayName").getAsString(),
						DynamicEffectCategory.parse(value.get("category").getAsString()),
						Integer.parseInt(value.get("color").getAsString(), 16),
						DynamicContentJson.decodeTexture(value.getAsJsonObject("icon")),
						value.has("particle") ? value.get("particle").getAsString() : null,
						attributes,
						value.get("tickInterval").getAsInt(),
						value.get("pulse").getAsFloat(),
						value.get("lethal").getAsBoolean(),
						value.get("instant").getAsBoolean(),
						value.get("slot").getAsInt(),
						value.has("rules") ? com.yeyito.littlechemistry.modifier.ModifierJson.decodeRules(
								value.getAsJsonObject("rules")) : null));
			}
		}
		List<DynamicPotionSpec> potions = new ArrayList<>();
		if (encoded.has("potions")) {
			for (JsonElement element : encoded.getAsJsonArray("potions")) {
				JsonObject value = element.getAsJsonObject();
				List<DynamicPotionEffect> potionEffects = new ArrayList<>();
				for (JsonElement entry : value.getAsJsonArray("effects")) {
					JsonObject effect = entry.getAsJsonObject();
					potionEffects.add(new DynamicPotionEffect(effect.get("effect").getAsString(),
							effect.get("duration").getAsInt(), effect.get("amplifier").getAsInt()));
				}
				List<DynamicBrewingRecipe> recipes = new ArrayList<>();
				if (value.has("recipes")) {
					for (JsonElement entry : value.getAsJsonArray("recipes")) {
						JsonObject recipe = entry.getAsJsonObject();
						recipes.add(new DynamicBrewingRecipe(recipe.get("base").getAsString(),
								recipe.get("reagent").getAsString()));
					}
				}
				String color = value.has("color") ? value.get("color").getAsString() : "";
				potions.add(new DynamicPotionSpec(value.get("id").getAsString(), value.get("displayName").getAsString(),
						potionEffects, color.isEmpty() ? -1 : Integer.parseInt(color, 16), recipes,
						value.get("slot").getAsInt()));
			}
		}
		List<com.yeyito.littlechemistry.modifier.DynamicModifierSpec> modifiers = new ArrayList<>();
		if (encoded.has("modifiers")) {
			for (JsonElement element : encoded.getAsJsonArray("modifiers")) {
				modifiers.add(com.yeyito.littlechemistry.modifier.ModifierJson.decode(element.getAsJsonObject()));
			}
		}
		return new DynamicAlchemy(effects, potions, modifiers);
	}
}
