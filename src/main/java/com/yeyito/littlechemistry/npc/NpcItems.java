package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** Item ids of NPC trades and gifts in the running game: making stacks, counting and taking them from a player. */
public final class NpcItems {
	private NpcItems() {
	}

	/** Whether the id names a real item now: a registered non-carrier item, or existing generated content. */
	public static boolean exists(String id) {
		return !stack(id, 1).isEmpty();
	}

	/** {@code count} of the item (one stack, capped at its max size), or empty when it does not exist. */
	public static ItemStack stack(String id, int count) {
		Identifier identifier = Identifier.tryParse(id);
		if (identifier == null) return ItemStack.EMPTY;
		ItemStack stack;
		if (LittleChemistry.MOD_ID.equals(identifier.getNamespace())) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(identifier);
			stack = definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
		} else {
			Item item = BuiltInRegistries.ITEM.getOptional(identifier).orElse(null);
			stack = item == null || item == Items.AIR || DynamicContentObjects.isCarrierItem(item)
					? ItemStack.EMPTY : new ItemStack(item);
		}
		if (stack.isEmpty()) return ItemStack.EMPTY;
		stack.setCount(Math.max(1, Math.min(count, stack.getMaxStackSize())));
		return stack;
	}

	/** Whether {@code stack} is the item {@code id} names (any damage, enchantments, or name). */
	public static boolean matches(ItemStack stack, String id) {
		if (stack.isEmpty()) return false;
		Identifier identifier = Identifier.tryParse(id);
		if (identifier == null) return false;
		if (LittleChemistry.MOD_ID.equals(identifier.getNamespace())) {
			DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
			return definition != null && definition.name().equals(identifier.getPath());
		}
		if (DynamicContentObjects.isCarrierItem(stack.getItem())) return false;
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(identifier);
	}

	public static int count(Inventory inventory, String id) {
		int total = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (matches(stack, id)) total += stack.getCount();
		}
		return total;
	}

	public static boolean has(Inventory inventory, List<DynamicNpcStack> wants) {
		for (DynamicNpcStack want : wants) if (count(inventory, want.item()) < want.count()) return false;
		return true;
	}

	/** Takes {@code wants} from the inventory; call only after {@link #has}. */
	public static void take(Inventory inventory, List<DynamicNpcStack> wants) {
		for (DynamicNpcStack want : wants) {
			int left = want.count();
			for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
				ItemStack stack = inventory.getItem(slot);
				if (!matches(stack, want.item())) continue;
				int taken = Math.min(left, stack.getCount());
				stack.shrink(taken);
				left -= taken;
			}
		}
		inventory.setChanged();
	}

	/** Gives {@code count} of the item (several stacks when needed), dropping what does not fit; false if unknown. */
	public static boolean give(ServerPlayer player, String id, int count) {
		ItemStack probe = stack(id, 1);
		if (probe.isEmpty()) return false;
		int left = count;
		while (left > 0) {
			ItemStack stack = stack(id, left);
			left -= stack.getCount();
			if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.getInventory().setChanged();
		return true;
	}

	/** {@code 3 Iron Ingot} with display names. */
	public static String describe(List<DynamicNpcStack> stacks) {
		StringBuilder text = new StringBuilder();
		for (DynamicNpcStack stack : stacks) {
			if (!text.isEmpty()) text.append(" + ");
			ItemStack probe = stack(stack.item(), 1);
			text.append(stack.count()).append(' ')
					.append(probe.isEmpty() ? stack.item() : probe.getHoverName().getString());
		}
		return text.toString();
	}
}
