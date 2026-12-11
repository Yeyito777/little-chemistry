package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.crafting.ItemIdentity;
import com.yeyito.littlechemistry.crafting.RecipeIngredient;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * How the judge reads a station's input slots: one short object per occupied slot (what it really is, never a custom
 * name; generated items by their content id and description) and an exact identity string for persisted judgements.
 */
public final class JudgeItems {
	/** Tag namespaces worth showing the judge (hosts' own roles such as hand tools); vanilla tags are noise. */
	private static final Set<String> VANILLA_TAG_NAMESPACES = Set.of("minecraft", "c", "fabric");

	private JudgeItems() {
	}

	/** The id the judge and recipes use for a stack: a generated content id or the registry item id. */
	public static String id(ItemStack stack) {
		Identifier content = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		return content != null ? content.toString() : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/**
	 * The judge's view of the slots. {@code width} lays out a grid ({@code x}, {@code y}); 0 for named or single
	 * slots (then {@code slotNames} may label them).
	 */
	public static JsonArray describe(List<ItemStack> slots, int width, List<String> slotNames) {
		JsonArray items = new JsonArray();
		for (int slot = 0; slot < slots.size(); slot++) {
			ItemStack stack = slots.get(slot);
			if (stack == null || stack.isEmpty()) continue;
			JsonObject item = new JsonObject();
			if (slotNames != null && slot < slotNames.size()) item.addProperty("slot", slotNames.get(slot));
			else if (width > 0) {
				item.addProperty("x", slot % width);
				item.addProperty("y", slot / width);
			} else item.addProperty("slot", slot);
			item.addProperty("item", id(stack));
			item.addProperty("name", ItemIdentity.realName(stack));
			if (stack.getCount() > 1) item.addProperty("count", stack.getCount());
			DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
			if (definition != null && definition.description() != null && !definition.description().isBlank()) {
				item.addProperty("description", JudgeText.line(definition.description(), 160));
			}
			if (stack.isDamageableItem()) item.addProperty("tool", true);
			JsonArray tags = new JsonArray();
			stack.typeHolder().tags().forEach(tag -> {
				if (!VANILLA_TAG_NAMESPACES.contains(tag.location().getNamespace())) tags.add(tag.location().toString());
			});
			if (!tags.isEmpty()) item.add("tags", tags);
			items.add(item);
		}
		return items;
	}

	/**
	 * Exact identity of the slots for persisted judgements: layout plus each occupied slot's id and (for non-generated
	 * stacks with data) a short digest of its components. Counts never matter. Readable, so judgements naming deleted
	 * content can be found ({@link #references}).
	 */
	public static String key(List<ItemStack> slots, int width) {
		List<String> parts = new ArrayList<>();
		for (int slot = 0; slot < slots.size(); slot++) {
			ItemStack stack = slots.get(slot);
			if (stack == null || stack.isEmpty()) continue;
			ItemStack normalized = RecipeIngredient.normalize(stack);
			String part = slot + "=" + id(normalized);
			if (DynamicContentObjects.definition(normalized) == null && !normalized.getComponentsPatch().isEmpty()) {
				part += "#" + digest(normalized.getComponentsPatch().toString());
			}
			parts.add(part);
		}
		return (width > 0 ? "w" + width : "s") + ":" + String.join(",", parts);
	}

	/** Whether an items key (see {@link #key}) names any of these generated contents ({@code ns:name} ids). */
	public static boolean references(String key, Set<String> contentIds) {
		for (String id : contentIds) if (key.contains("=" + id + ",") || key.contains("=" + id + "|")
				|| key.contains("=" + id + "#") || key.endsWith("=" + id)) return true;
		return false;
	}

	static String digest(String text) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash, 0, 6);
		} catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}
}
