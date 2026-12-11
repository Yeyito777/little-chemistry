package com.yeyito.littlechemistry.modifier;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.EnumSet;
import java.util.Set;

/** What kind of thing a stack is, for item modifier targets and default scopes (generated items answer the same tags). */
public final class ItemKinds {
	private ItemKinds() {
	}

	public static Set<ModifierTarget> of(ItemStack stack) {
		EnumSet<ModifierTarget> kinds = EnumSet.noneOf(ModifierTarget.class);
		if (stack == null || stack.isEmpty()) return kinds;
		kinds.add(ModifierTarget.ITEM);
		if (stack.has(DataComponents.WEAPON) || stack.is(ItemTags.MELEE_WEAPON_ENCHANTABLE)
				|| stack.is(ItemTags.SHARP_WEAPON_ENCHANTABLE) || stack.is(ItemTags.MACE_ENCHANTABLE)) {
			kinds.add(ModifierTarget.MELEE);
		}
		if (stack.is(ItemTags.BOW_ENCHANTABLE) || stack.is(ItemTags.CROSSBOW_ENCHANTABLE)
				|| stack.is(ItemTags.TRIDENT_ENCHANTABLE)) {
			kinds.add(ModifierTarget.RANGED);
		}
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable != null && (equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR
				|| equippable.slot().getType() == EquipmentSlot.Type.ANIMAL_ARMOR)) {
			kinds.add(ModifierTarget.ARMOR);
		}
		// Mining tools: a sword's tool component (cobwebs) does not make it a tool.
		if (stack.has(DataComponents.TOOL) && stack.is(ItemTags.MINING_ENCHANTABLE)) kinds.add(ModifierTarget.TOOL);
		if (stack.has(DataComponents.CONSUMABLE)) kinds.add(ModifierTarget.CONSUMABLE);
		return kinds;
	}

	/** Whether {@code spec} may go on {@code stack}. */
	public static boolean fits(DynamicModifierSpec spec, ItemStack stack) {
		if (!spec.itemTarget()) return false;
		if (spec.targets().contains(ModifierTarget.ITEM)) return !stack.isEmpty();
		for (ModifierTarget kind : of(stack)) if (spec.targets().contains(kind)) return true;
		return false;
	}

	/** Where the stack must be: the modifier's own scope, else worn for armor, mainhand for weapons/tools, carried else. */
	public static ItemScope scope(DynamicModifierSpec spec, ItemStack stack) {
		if (spec.scope() != null) return spec.scope();
		Set<ModifierTarget> kinds = of(stack);
		if (kinds.contains(ModifierTarget.ARMOR)) return ItemScope.WORN;
		if (kinds.contains(ModifierTarget.MELEE) || kinds.contains(ModifierTarget.RANGED)
				|| kinds.contains(ModifierTarget.TOOL)) return ItemScope.MAINHAND;
		if (stack.has(DataComponents.EQUIPPABLE)) return ItemScope.WORN;
		return ItemScope.HANDS;
	}
}
