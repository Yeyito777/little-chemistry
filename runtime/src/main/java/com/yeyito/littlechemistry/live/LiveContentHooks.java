package com.yeyito.littlechemistry.live;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Engine call sites for live features' per-content registrations ({@link Live#onStackCreated}, {@link Live#tooltip}).
 * Lock-free: stacks are created and tooltips drawn on many threads, and only features that registered such a handler
 * are listed, so content without one costs a map lookup.
 */
public final class LiveContentHooks {
	private static final Map<String, LiveFeatureContext> BY_NAME = new ConcurrentHashMap<>();

	private LiveContentHooks() {
	}

	static void register(LiveFeatureContext context) {
		BY_NAME.put(context.name(), context);
	}

	static void unregister(LiveFeatureContext context) {
		BY_NAME.remove(context.name(), context);
	}

	/** Called by the engine after it built a stack of generated content {@code name}. */
	public static void stackCreated(String name, ItemStack stack) {
		if (BY_NAME.isEmpty() || name == null) return;
		LiveFeatureContext context = BY_NAME.get(name);
		if (context != null) context.stackCreated(stack);
	}

	/** Called while a generated stack's tooltip is built, right after the item's own lines. */
	public static void tooltip(String name, ItemStack stack, Consumer<Component> lines, boolean advanced) {
		if (BY_NAME.isEmpty() || name == null) return;
		LiveFeatureContext context = BY_NAME.get(name);
		if (context != null) context.appendTooltip(stack, lines, advanced);
	}
}
