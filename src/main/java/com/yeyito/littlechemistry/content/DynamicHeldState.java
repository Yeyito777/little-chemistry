package com.yeyito.littlechemistry.content;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-stack values of a held model's declared {@code state.<name>} variables, stored in the
 * {@code little_chemistry:held_state} component so they save with the stack and reach every client with it. Item
 * behavior writes them on the server (spin a drill while it mines, open a lid, fill a gauge); the model's animation
 * channels read them. Changing a value never replays the hand's re-equip animation or resets block breaking.
 */
public record DynamicHeldState(Map<String, Float> values) {
	public static final int MAX_VALUES = DynamicRig.MAX_STATES;
	public static final DynamicHeldState EMPTY = new DynamicHeldState(Map.of());
	public static final Codec<DynamicHeldState> CODEC = Codec.unboundedMap(Codec.STRING, Codec.FLOAT)
			.xmap(DynamicHeldState::new, DynamicHeldState::values);
	public static final StreamCodec<ByteBuf, DynamicHeldState> STREAM_CODEC = ByteBufCodecs
			.<ByteBuf, String, Float, Map<String, Float>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.FLOAT,
					MAX_VALUES)
			.map(DynamicHeldState::new, DynamicHeldState::values);

	public DynamicHeldState {
		Map<String, Float> copied = new LinkedHashMap<>();
		if (values != null) {
			for (var entry : values.entrySet()) {
				if (entry.getKey() == null || entry.getValue() == null || !Float.isFinite(entry.getValue())) continue;
				if (copied.size() < MAX_VALUES) copied.put(entry.getKey(), entry.getValue());
			}
		}
		values = Map.copyOf(copied);
	}

	/** The value of {@code state.<name>} on this stack; 0 when unset. */
	public static double get(ItemStack stack, String name) {
		DynamicHeldState state = stack.get(DynamicContentObjects.HELD_STATE);
		if (state == null) return 0;
		Float value = state.values.get(name);
		return value == null ? 0 : value;
	}

	public static boolean getBoolean(ItemStack stack, String name) {
		return get(stack, name) != 0;
	}

	/** Sets {@code state.<name>} on this stack (call on the server); unchanged values send nothing. */
	public static void set(ItemStack stack, String name, double value) {
		if (stack.isEmpty() || name == null || !name.matches("[a-z][a-z0-9_]{0,31}") || !Double.isFinite(value)) return;
		DynamicHeldState current = stack.getOrDefault(DynamicContentObjects.HELD_STATE, EMPTY);
		Float previous = current.values.get(name);
		float next = (float) value;
		if (previous == null ? next == 0 : previous == next) return;
		Map<String, Float> values = new LinkedHashMap<>(current.values);
		if (next == 0) values.remove(name);
		else if (values.size() < MAX_VALUES || values.containsKey(name)) values.put(name, next);
		else return;
		if (values.isEmpty()) stack.remove(DynamicContentObjects.HELD_STATE);
		else stack.set(DynamicContentObjects.HELD_STATE, new DynamicHeldState(values));
	}

	public static void setBoolean(ItemStack stack, String name, boolean value) {
		set(stack, name, value ? 1 : 0);
	}

	/** True when two stacks differ only in their held-model state, so the change is purely visual. */
	public static boolean onlyStateDiffers(ItemStack previous, ItemStack next) {
		if (previous.getItem() != next.getItem() || previous.getCount() != next.getCount()) return false;
		if (java.util.Objects.equals(previous.get(DynamicContentObjects.HELD_STATE),
				next.get(DynamicContentObjects.HELD_STATE))) return false;
		ItemStack left = previous.copy();
		ItemStack right = next.copy();
		left.remove(DynamicContentObjects.HELD_STATE);
		right.remove(DynamicContentObjects.HELD_STATE);
		return ItemStack.isSameItemSameComponents(left, right);
	}
}
