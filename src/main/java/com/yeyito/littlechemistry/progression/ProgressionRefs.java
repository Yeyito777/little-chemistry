package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Resolves progression references ({@code self}, {@code content:<name>}, vanilla ids, {@code #tags}) at runtime. */
public final class ProgressionRefs {
	private ProgressionRefs() {
	}

	/** The generated content a reference names (self or content:x), or null for vanilla ids and tags. */
	public static @Nullable String contentName(String reference, String owner) {
		if (reference.equals("self")) return owner;
		if (reference.startsWith("content:")) return reference.substring("content:".length());
		return null;
	}

	/** A stack of the referenced item, or EMPTY when it does not exist (deleted content, unknown id). */
	public static ItemStack stack(String reference, String owner, int count) {
		String content = contentName(reference, owner);
		if (content != null) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(content);
			if (definition == null) return ItemStack.EMPTY;
			ItemStack stack = DynamicContentObjects.createStack(definition);
			stack.setCount(Math.max(1, Math.min(count, stack.getMaxStackSize())));
			return stack;
		}
		if (reference.startsWith("#")) return ItemStack.EMPTY;
		Identifier id = Identifier.tryParse(reference);
		if (id == null) return ItemStack.EMPTY;
		Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
		if (item == Items.AIR) return ItemStack.EMPTY;
		return new ItemStack(item, Math.max(1, Math.min(count, item.getDefaultMaxStackSize())));
	}

	/** Whether a reference resolves to a real item now. */
	public static boolean itemExists(String reference, String owner) {
		String content = contentName(reference, owner);
		if (content != null) return DynamicContentCatalog.find(content) != null;
		if (reference.startsWith("#")) {
			Identifier id = Identifier.tryParse(reference.substring(1));
			return id != null;
		}
		Identifier id = Identifier.tryParse(reference);
		return id != null && BuiltInRegistries.ITEM.containsKey(id) && !id.getPath().equals("air");
	}

	public static boolean matchesItem(ItemStack stack, String reference, String owner) {
		if (stack.isEmpty()) return false;
		String content = contentName(reference, owner);
		Identifier contentId = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		if (content != null) {
			return contentId != null && LittleChemistry.MOD_ID.equals(contentId.getNamespace()) && contentId.getPath().equals(content);
		}
		if (DynamicContentObjects.isCarrierItem(stack.getItem())) return false;
		if (reference.startsWith("#")) {
			Identifier tag = Identifier.tryParse(reference.substring(1));
			return tag != null && stack.is(TagKey.create(Registries.ITEM, tag));
		}
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(reference);
	}

	public static boolean matchesEntity(Entity entity, String reference, String owner) {
		String content = contentName(reference, owner);
		if (content != null) {
			return entity instanceof DynamicCarrierEntity carrier && carrier.contentId() != null
					&& carrier.contentId().getPath().equals(content);
		}
		if (entity instanceof DynamicCarrierEntity) return false;
		if (reference.startsWith("#")) {
			Identifier tag = Identifier.tryParse(reference.substring(1));
			return tag != null && entity.typeHolder().is(TagKey.create(Registries.ENTITY_TYPE, tag));
		}
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(reference);
	}

	/** Readable name of a reference for labels: the content's display name or the item/entity's own name. */
	public static String displayName(String reference, String owner) {
		String content = contentName(reference, owner);
		if (content != null) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(content);
			return definition == null ? content.replace('_', ' ') : definition.displayName();
		}
		if (reference.startsWith("#")) return "any " + reference.substring(reference.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
		Identifier id = Identifier.tryParse(reference);
		if (id == null) return reference;
		try {
			Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
			if (item != null && item != Items.AIR) return item.getName(new ItemStack(item)).getString();
			var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
			if (type != null) return type.getDescription().getString();
		} catch (RuntimeException unbound) {
			// Item components are bound only once a world's registries load (previews in tests): use the id.
		}
		StringBuilder words = new StringBuilder();
		for (String word : id.getPath().substring(id.getPath().lastIndexOf('/') + 1).split("_")) {
			if (word.isEmpty()) continue;
			if (!words.isEmpty()) words.append(' ');
			words.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return words.toString();
	}
}
