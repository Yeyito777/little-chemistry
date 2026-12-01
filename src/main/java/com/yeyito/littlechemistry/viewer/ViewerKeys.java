package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;

/**
 * Identity used to match a hovered stack against recipe slots. Generated content is identified by its
 * logical content ID rather than its shared carrier item; potions keep their potion as a subtype.
 */
public final class ViewerKeys {
	private ViewerKeys() {
	}

	public static String key(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return "";
		Identifier content = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		if (content != null) return "content:" + content;
		String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
		if (potion != null && potion.potion().isPresent()) {
			return item + "|" + potion.potion().get().getRegisteredName();
		}
		return item;
	}

	/** The content name of a generated stack, or null for ordinary items. */
	public static String contentName(ItemStack stack) {
		if (stack == null || stack.isEmpty() || DynamicContentObjects.CONTENT_ID == null) return null;
		Identifier content = stack.get(DynamicContentObjects.CONTENT_ID);
		return content == null ? null : content.getPath();
	}
}
