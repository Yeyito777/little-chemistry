package com.yeyito.littlechemistry.host;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Server-side reads of the live catalog for host code (UI, commands, game rules). */
public final class RuntimeCatalog {
	private RuntimeCatalog() {
	}

	/** Every definition, all hosts. Empty before the server's content has loaded. */
	public static List<DynamicContentDefinition> definitions() {
		DynamicContentManager manager = DynamicContentManager.active();
		return manager == null ? List.of() : manager.definitions();
	}

	/** The definitions a host owns. */
	public static List<DynamicContentDefinition> definitions(RuntimeHost host) {
		return definitions(host.namespace());
	}

	public static List<DynamicContentDefinition> definitions(String host) {
		return definitions().stream().filter(definition -> definition.host().equals(host)).toList();
	}

	/** By {@code little_chemistry:<name>} or {@code <host>:<name>}; null when absent. */
	public static DynamicContentDefinition find(Identifier id) {
		DynamicContentManager manager = DynamicContentManager.active();
		return manager == null ? null : manager.findDefinition(id);
	}

	/** A stack of {@code count} (clamped to the stack size) of an item-backed definition. */
	public static ItemStack stackOf(DynamicContentDefinition definition, int count) {
		ItemStack stack = DynamicContentObjects.createStack(definition);
		stack.setCount(Math.max(1, Math.min(count, stack.getMaxStackSize())));
		return stack;
	}
}
