package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;

/** Which generated content a player holds, wears, carries, or rides: one pass over the inventory. */
public record AbilityPresence(String mainHand, String offHand, Set<String> worn, Set<String> carried, String riding) {
	public static final AbilityPresence NONE = new AbilityPresence(null, null, Set.of(), Set.of(), null);
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
			EquipmentSlot.FEET};

	public static AbilityPresence of(Player player) {
		if (player == null) return NONE;
		Set<String> worn = new HashSet<>();
		for (EquipmentSlot slot : ARMOR) {
			String name = name(player.getItemBySlot(slot));
			if (name != null) worn.add(name);
		}
		Set<String> carried = new HashSet<>(worn);
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			String name = name(inventory.getItem(slot));
			if (name != null) carried.add(name);
		}
		String riding = player.getVehicle() instanceof DynamicCarrierEntity carrier && carrier.contentId() != null
				? carrier.contentId().getPath() : null;
		return new AbilityPresence(name(player.getMainHandItem()), name(player.getOffhandItem()), worn, carried, riding);
	}

	/** The content name a stack carries, or null for anything else. */
	public static String name(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		Identifier id = stack.get(DynamicContentObjects.CONTENT_ID);
		return id == null ? null : id.getPath();
	}

	public boolean holds(String content) {
		return content.equals(mainHand) || content.equals(offHand);
	}

	/** Whether {@code content} is present in {@code scope} (GRANTED is decided by grants, not presence). */
	public boolean has(String content, DynamicAbilityScope scope) {
		return switch (scope) {
			case HELD -> holds(content);
			case WORN -> worn.contains(content);
			case CARRIED -> carried.contains(content);
			case RIDING -> content.equals(riding);
			case ALWAYS -> true;
			case GRANTED, NATURAL -> false;
		};
	}

	/** The stack that makes {@code content} present, preferring hands, then armor, then the inventory. */
	public static ItemStack sourceStack(Player player, String content) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			if (content.equals(name(stack))) return stack;
		}
		for (EquipmentSlot slot : ARMOR) {
			ItemStack stack = player.getItemBySlot(slot);
			if (content.equals(name(stack))) return stack;
		}
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (content.equals(name(stack))) return stack;
		}
		return ItemStack.EMPTY;
	}

	public static InteractionHand handOf(Player player, String content) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (content.equals(name(player.getItemInHand(hand)))) return hand;
		}
		return null;
	}
}
