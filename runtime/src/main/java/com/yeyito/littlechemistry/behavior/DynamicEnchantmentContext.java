package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * One generated enchantment at work on the server: the item carrying it, its level on that item, the equipment slot
 * the item is in (null for a fired projectile's weapon), the entity holding or wearing it (null when nobody does, e.g. a
 * dispenser-fired arrow), and the tome definition that defines the enchantment.
 */
public record DynamicEnchantmentContext(ServerLevel level, DynamicContentDefinition definition, ItemStack stack,
		int enchantmentLevel, @Nullable EquipmentSlot slot, @Nullable LivingEntity owner) {
	public DynamicEnchantmentSpec spec() {
		return definition.enchantment();
	}

	/** Damages the enchanted item like vanilla durability use (breaks it when used up). */
	public void damageItem(int amount) {
		if (owner != null && slot != null) stack.hurtAndBreak(amount, owner, slot);
		else stack.hurtAndBreak(amount, level, null, item -> { });
	}
}
