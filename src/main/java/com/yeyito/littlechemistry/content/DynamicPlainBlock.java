package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A generated block placed as a plain block: no block entity, just a block state of one of the pre-registered plain
 * carriers ({@code little_chemistry:plain_<n>}), bound to the definition at runtime. Millions can fill a world (walls,
 * floors, ceiling tiles, lights of a generated level) for what vanilla blocks cost: chunk-meshed, light from the block
 * state, no per-block data. {@code states} are its named states, first is the default; behaviors switch them with
 * {@code PlainBlocks.set(level, pos, "off")}, generators place them with {@code PlainBlocks.state(definition, ...)}.
 *
 * @param slot the carrier it is bound to, assigned when committed (-1 before)
 */
public record DynamicPlainBlock(List<DynamicPlainState> states, int slot) {
	public static final int MAX_STATES = 8;

	public DynamicPlainBlock {
		states = states == null || states.isEmpty() ? List.of(DynamicPlainState.of("default")) : List.copyOf(states);
		if (states.size() > MAX_STATES) {
			ValidationProblems.report("A plain block has at most " + MAX_STATES + " states, got " + states.size());
		}
		Set<String> names = new HashSet<>();
		for (DynamicPlainState state : states) {
			if (state.name() != null && !names.add(state.name())) {
				ValidationProblems.report("Plain block state '" + state.name() + "' is declared twice");
			}
		}
		for (DynamicPlainState state : states) {
			String dark = state.flicker() == null ? null : state.flicker().darkState();
			if (dark != null && (!names.contains(dark) || dark.equals(state.name()))) {
				ValidationProblems.report("Plain block state '" + state.name() + "' flickers towards '" + dark
						+ "', which is not another of its states " + names);
			}
		}
	}

	/** A plain block with a single state: the block as defined. */
	public static DynamicPlainBlock single() {
		return new DynamicPlainBlock(List.of(DynamicPlainState.of("default")), -1);
	}

	/** A plain block with these named states, all the block as defined until refined with {@link #with}. */
	public static DynamicPlainBlock of(String... names) {
		List<DynamicPlainState> states = new ArrayList<>();
		for (String name : names) states.add(DynamicPlainState.of(name));
		return new DynamicPlainBlock(states, -1);
	}

	/** A plain block with these states (the first is the default). */
	public static DynamicPlainBlock of(DynamicPlainState... states) {
		return new DynamicPlainBlock(List.of(states), -1);
	}

	/** Replaces the state of the same name (or adds it). */
	public DynamicPlainBlock with(DynamicPlainState state) {
		List<DynamicPlainState> next = new ArrayList<>(states);
		int index = index(state.name());
		if (index >= 0) next.set(index, state);
		else next.add(state);
		return new DynamicPlainBlock(next, slot);
	}

	public DynamicPlainBlock withSlot(int value) {
		return new DynamicPlainBlock(states, value);
	}

	public int index(String name) {
		for (int index = 0; index < states.size(); index++) if (states.get(index).name().equals(name)) return index;
		return -1;
	}

	public @Nullable DynamicPlainState state(int index) {
		return index >= 0 && index < states.size() ? states.get(index) : null;
	}

	public List<String> names() {
		return states.stream().map(DynamicPlainState::name).toList();
	}

	JsonObject encode() {
		JsonObject encoded = new JsonObject();
		JsonArray array = new JsonArray();
		for (DynamicPlainState state : states) array.add(state.encode());
		encoded.add("states", array);
		encoded.addProperty("slot", slot);
		return encoded;
	}

	static DynamicPlainBlock decode(JsonObject encoded) {
		List<DynamicPlainState> states = new ArrayList<>();
		if (encoded.get("states") instanceof JsonArray array) {
			for (JsonElement state : array) states.add(DynamicPlainState.decode(state.getAsJsonObject()));
		}
		return new DynamicPlainBlock(states, encoded.has("slot") ? encoded.get("slot").getAsInt() : -1);
	}
}
