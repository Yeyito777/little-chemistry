package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What an item really is, as opposed to what a player wrote on it. A renamed stack ("Diamond of Infinite Power" on a
 * dirt block) must never reach the AI or a recipe identity under its custom name: ingredients are described and cached
 * by registry id, the invention's own name, and the components that change what the item is.
 */
public final class ItemIdentity {
	/**
	 * Components that carry free text put on a stack by a player (an anvil, a signed book) or a command. They never
	 * change what an item is, so recipe identity and AI descriptions ignore them; the AI never sees book pages or lore,
	 * so keying a recipe by them would only let players re-roll it by rewording. {@code item_name} stays: the game
	 * itself sets it for real variants (the Ominous Banner) and players cannot.
	 */
	static final List<DataComponentType<?>> PLAYER_TEXT = List.of(
			DataComponents.CUSTOM_NAME,
			DataComponents.LORE,
			DataComponents.WRITABLE_BOOK_CONTENT,
			DataComponents.WRITTEN_BOOK_CONTENT);

	private ItemIdentity() {
	}

	/**
	 * A copy without player-written text; components the item type itself defines (a written book's default name) are
	 * restored to their prototype value rather than dropped.
	 */
	public static ItemStack withoutPlayerText(ItemStack stack) {
		if (stack.isEmpty()) return ItemStack.EMPTY;
		ItemStack clean = stack.copy();
		for (DataComponentType<?> type : PLAYER_TEXT) reset(clean, type);
		return clean;
	}

	/** The item's real name: its type's (or invention's) name, never a custom name or book title. */
	public static String realName(ItemStack stack) {
		if (stack.isEmpty()) return "";
		return withoutPlayerText(stack).getItemName().getString();
	}

	/**
	 * Whether an anvil may give {@code input} the name {@code name}. Only name tags take new names (they name mobs, not
	 * ingredients); every other item may keep its current name or have it cleared, but never gets a new one.
	 */
	public static boolean anvilMayName(ItemStack input, String name) {
		if (name == null || StringUtil.isBlank(name)) return true;
		if (input.isEmpty() || input.is(Items.NAME_TAG)) return true;
		return name.equals(input.getHoverName().getString());
	}

	/** Whether the anvil's name field may be edited for this input at all. */
	public static boolean anvilNameEditable(ItemStack input) {
		return input.is(Items.NAME_TAG);
	}

	/**
	 * Custom names (and book titles) on {@code stacks} mapped to the real names that replace them in AI-facing text.
	 * Lore is left alone: generated behavior writes lore as item state and may key its recipes by it.
	 */
	public static Map<String, String> playerTextReplacements(Iterable<ItemStack> stacks) {
		Map<String, String> replacements = new LinkedHashMap<>();
		for (ItemStack stack : stacks) {
			if (stack == null || stack.isEmpty()) continue;
			String real = realName(stack);
			var custom = stack.getCustomName();
			if (custom != null) {
				String text = custom.getString();
				if (!StringUtil.isBlank(text) && !text.equals(real)) replacements.putIfAbsent(text, real);
			}
		}
		return replacements;
	}

	/** Replaces every whole occurrence of player text (not inside a longer word) with its replacement. */
	public static String scrub(String text, Map<String, String> replacements) {
		if (text == null || text.isEmpty() || replacements.isEmpty()) return text;
		// Longest first, so "Diamond of Infinite Power" wins over another stack named "Power".
		List<String> keys = replacements.keySet().stream()
				.sorted((first, second) -> Integer.compare(second.length(), first.length())).toList();
		StringBuilder alternatives = new StringBuilder();
		for (String key : keys) {
			if (!alternatives.isEmpty()) alternatives.append('|');
			alternatives.append(Pattern.quote(key));
		}
		Matcher matcher = Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + alternatives + ")(?![\\p{L}\\p{N}])")
				.matcher(text);
		StringBuilder result = new StringBuilder();
		while (matcher.find()) {
			matcher.appendReplacement(result, Matcher.quoteReplacement(replacements.get(matcher.group())));
		}
		matcher.appendTail(result);
		return result.toString();
	}

	/** Deep copy of {@code element} with player text scrubbed from every string and object key. */
	public static JsonElement scrub(JsonElement element, Map<String, String> replacements) {
		if (element == null || replacements.isEmpty()) return element == null ? null : element.deepCopy();
		if (element instanceof JsonObject object) {
			JsonObject result = new JsonObject();
			for (var entry : object.entrySet()) {
				result.add(scrub(entry.getKey(), replacements), scrub(entry.getValue(), replacements));
			}
			return result;
		}
		if (element instanceof JsonArray array) {
			JsonArray result = new JsonArray();
			for (JsonElement value : array) result.add(scrub(value, replacements));
			return result;
		}
		if (element instanceof JsonPrimitive primitive && primitive.isString()) {
			return new JsonPrimitive(scrub(primitive.getAsString(), replacements));
		}
		return element.deepCopy();
	}

	/**
	 * Generated workstation code may describe inputs by hover name in its AI context or cache discriminator; those
	 * strings are rewritten to real names so a custom name neither reaches the AI nor keys the cache.
	 */
	public static WorkstationRecipeRequest scrub(WorkstationRecipeRequest request, Iterable<ItemStack> stacks) {
		if (request == null) return null;
		Map<String, String> replacements = playerTextReplacements(stacks);
		if (replacements.isEmpty()) return request;
		WorkstationRecipeRequest.Builder builder = WorkstationRecipeRequest.builder(request.processId());
		for (WorkstationRecipeRequest.Ingredient ingredient : request.ingredients()) {
			builder.ingredient(ingredient.slotId(), ingredient.count(), ingredient.use());
		}
		builder.cacheDiscriminator(scrub(request.cacheDiscriminator(), replacements));
		builder.aiContext((JsonObject) scrub(request.aiContext(), replacements));
		return builder.build();
	}

	private static <T> void reset(ItemStack stack, DataComponentType<T> type) {
		T prototype = stack.getItem().components().get(type);
		if (prototype == null) stack.remove(type);
		else stack.set(type, prototype);
	}
}
