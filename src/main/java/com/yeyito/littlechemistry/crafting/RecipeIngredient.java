package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.ai.generation.DynamicContentAiDescription;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Set;

/** Exact-stack recipe ingredient helpers shared by crafting and smelting. */
public final class RecipeIngredient {
	private static final java.util.List<java.util.function.Consumer<ItemStack>> IDENTITY_STRIPPERS =
			new java.util.concurrent.CopyOnWriteArrayList<>();

	private RecipeIngredient() {
	}

	/**
	 * Lets a host remove its own per-stack bookkeeping from ingredient identity (e.g. which portable table a stack is),
	 * so it never makes a different recipe. Runs on a one-item copy.
	 */
	public static void addIdentityStripper(java.util.function.Consumer<ItemStack> strip) {
		IDENTITY_STRIPPERS.add(strip);
	}

	public static ItemStack normalize(ItemStack stack) {
		if (stack.isEmpty()) return ItemStack.EMPTY;
		// Player-written names, lore, and book text never make a different ingredient.
		ItemStack normalized = ItemIdentity.withoutPlayerText(stack.copyWithCount(1));
		if (normalized.has(DataComponents.DAMAGE)) normalized.setDamageValue(0);
		for (java.util.function.Consumer<ItemStack> strip : IDENTITY_STRIPPERS) strip.accept(normalized);
		if (com.yeyito.littlechemistry.content.DynamicContentObjects.STORAGE_ID != null) {
			normalized.remove(com.yeyito.littlechemistry.content.DynamicContentObjects.STORAGE_ID);
		}
		return normalized;
	}

	public static boolean matches(ItemStack expected, ItemStack candidate) {
		return same(normalize(expected), normalize(candidate));
	}

	/**
	 * Recipe identity of an ingredient. An invented item is its content: its own live code may write components onto
	 * a stack (an armor bonus while held, stored data), and such a stack must still be that ingredient. Vanilla items
	 * keep exact component matching (a water bottle is not an awkward potion).
	 */
	public static boolean same(ItemStack first, ItemStack second) {
		Identifier firstContent = contentId(first);
		Identifier secondContent = contentId(second);
		if (firstContent != null || secondContent != null) {
			return firstContent != null && firstContent.equals(secondContent) && first.getItem() == second.getItem();
		}
		return ItemStack.isSameItemSameComponents(first, second);
	}

	/** Hash consistent with {@link #same}. */
	public static int hash(ItemStack stack) {
		if (stack.isEmpty()) return 0;
		Identifier content = contentId(stack);
		return content == null ? ItemStack.hashItemAndComponents(stack)
				: 31 * stack.getItem().hashCode() + content.hashCode();
	}

	private static Identifier contentId(ItemStack stack) {
		var type = DynamicContentObjects.CONTENT_ID;
		return type == null || stack.isEmpty() ? null : stack.get(type);
	}

	static boolean referencesDynamicContent(ItemStack stack, Set<String> names) {
		var contentId = stack.get(DynamicContentObjects.CONTENT_ID);
		return contentId != null && Engine.NAMESPACE.equals(contentId.getNamespace())
				&& names.contains(contentId.getPath());
	}

	static boolean referencesUnavailableDynamicContent(ItemStack stack) {
		var contentId = stack.get(DynamicContentObjects.CONTENT_ID);
		return contentId != null && Engine.NAMESPACE.equals(contentId.getNamespace())
				&& DynamicContentCatalog.find(contentId.getPath()) == null;
	}

	static void describe(ItemStack stack, JsonObject destination, DynamicContentManager contentManager,
			Map<String, DynamicContentDefinition> dynamicIngredients) {
		if (stack.isEmpty()) {
			destination.addProperty("empty", true);
			return;
		}
		destination.addProperty("itemId", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		// The real name, never a custom (anvil) name: a renamed stack must not tell the AI it is something else.
		destination.addProperty("displayName", ItemIdentity.realName(stack));
		Identifier itemModel = stack.get(DataComponents.ITEM_MODEL);
		if (itemModel != null) destination.addProperty("itemModelId", itemModel.toString());
		var equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable != null && equippable.assetId().isPresent()) {
			destination.addProperty("equipmentAssetId", equippable.assetId().get().identifier().toString());
		}
		var dynamicId = stack.get(DynamicContentObjects.CONTENT_ID);
		if (dynamicId == null) return;
		String id = dynamicId.toString();
		destination.addProperty("dynamicContentId", id);
		DynamicContentDefinition definition = contentManager == null ? null : contentManager.findDefinition(dynamicId);
		if (definition != null) dynamicIngredients.putIfAbsent(id, definition);
		else destination.addProperty("dynamicDefinitionUnavailable", true);
	}

	static JsonArray describeDynamicIngredients(Map<String, DynamicContentDefinition> dynamicIngredients) {
		JsonArray definitions = new JsonArray();
		dynamicIngredients.values().stream()
				.map(DynamicContentAiDescription::describe)
				.forEach(definitions::add);
		return definitions;
	}
}
