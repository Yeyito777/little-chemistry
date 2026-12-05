package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A bounded drop rolled independently when a generated entity dies. {@code item} is a registered item ID, or
 * {@code little_chemistry:<name>} for generated content, including the entity's own spawner item.
 */
public record DynamicEntityDrop(Identifier item, int minimum, int maximum, double chance) {
	public DynamicEntityDrop {
		if (item == null) throw new IllegalArgumentException("Entity drop item is required");
		if (minimum < 0 || maximum < minimum || maximum > 64) {
			throw new IllegalArgumentException("Entity drop counts must satisfy 0 <= minimum <= maximum <= 64");
		}
		if (!Double.isFinite(chance) || chance < 0.0 || chance > 1.0) {
			throw new IllegalArgumentException("Entity drop chance must be between 0 and 1");
		}
	}

	/** Whether this drop names generated content rather than a registered item. */
	public boolean generated() {
		return LittleChemistry.MOD_ID.equals(item.getNamespace());
	}

	/**
	 * One item of this drop, or empty when its target is gone (deleted generated content) or is carrier
	 * infrastructure.
	 */
	public ItemStack createStack() {
		if (generated()) {
			DynamicContentDefinition target = DynamicContentCatalog.find(item);
			return target == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(target);
		}
		var registered = BuiltInRegistries.ITEM.getOptional(item).orElse(null);
		if (registered == null || registered == Items.AIR || DynamicContentObjects.isCarrierItem(registered)) {
			return ItemStack.EMPTY;
		}
		return new ItemStack(registered);
	}
}
