package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicCarrierBlockItem;
import com.yeyito.littlechemistry.content.DynamicItemCarrier;
import com.yeyito.littlechemistry.content.DynamicItemTags;
import net.minecraft.core.HolderSet;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Generated content shares a few carrier items, so per-definition tag membership ({@link DynamicItemTags}) is answered
 * here. These override {@code TypedInstance}'s defaults; any other stack pays one type check.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackTagsMixin {
	public boolean is(TagKey<Item> tag) {
		ItemStack self = (ItemStack) (Object) this;
		if (self.typeHolder().is(tag)) return true;
		Item item = self.getItem();
		return (item instanceof DynamicItemCarrier || item instanceof DynamicCarrierBlockItem)
				&& DynamicItemTags.has(self, tag);
	}

	public boolean is(HolderSet<Item> set) {
		ItemStack self = (ItemStack) (Object) this;
		if (set.contains(self.typeHolder())) return true;
		Item item = self.getItem();
		if (!(item instanceof DynamicItemCarrier) && !(item instanceof DynamicCarrierBlockItem)) return false;
		var key = set.unwrapKey();
		return key.isPresent() && DynamicItemTags.has(self, key.get());
	}
}
