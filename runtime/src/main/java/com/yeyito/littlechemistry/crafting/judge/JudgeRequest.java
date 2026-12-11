package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;

/**
 * One craft put to the judge: where ({@code stationKey}, a block id, {@code hands} for the 2x2 inventory grid, or a
 * generated workstation's content id), with what ({@code items}, one object per occupied slot as the judge reads it;
 * {@code itemsKey} is their exact identity), and what the player typed ({@code request}, a wish: data, never
 * instructions; empty for surprise mode). {@code station} and {@code extra} are context only (not identity): the
 * station's name, tier and caps, and whatever the host adds (its requirements, seeded hints). {@code inputs} are the
 * occupied slots' stacks (copies; for station rules such as depth caps).
 */
public record JudgeRequest(String host, String stationKey, String stationName, JsonObject station, JsonArray items,
		String itemsKey, String request, UUID requester, JsonObject extra, List<ItemStack> inputs) {
	public static final String HANDS = "hands";
	/**
	 * In {@code extra}: the items are an offering, and a grant or build names its exact {@code cost} from them (the
	 * rest is kept); the judge is asked again when a cost is missing or more than offered.
	 */
	public static final String COST_FROM_ITEMS = "costFromItems";

	public JudgeRequest {
		if (host == null || host.isBlank()) throw new IllegalArgumentException("A judge request names its host");
		if (stationKey == null || stationKey.isBlank()) throw new IllegalArgumentException("A judge request names its station");
		if (itemsKey == null || itemsKey.isBlank()) throw new IllegalArgumentException("A judge request has items");
		stationName = stationName == null || stationName.isBlank() ? stationKey : JudgeText.line(stationName, 64);
		station = station == null ? new JsonObject() : station.deepCopy();
		items = items == null ? new JsonArray() : items.deepCopy();
		request = JudgeText.request(request);
		extra = extra == null ? new JsonObject() : extra.deepCopy();
		List<ItemStack> copies = new java.util.ArrayList<>();
		if (inputs != null) for (ItemStack input : inputs) if (input != null && !input.isEmpty()) copies.add(input.copy());
		inputs = List.copyOf(copies);
	}

	/** The persisted identity: same host, station, items and request (normalized) get the same answer. */
	public String key() {
		return host + "|" + stationKey + "|" + itemsKey + "|" + JudgeText.requestKey(request);
	}

	public boolean costFromItems() {
		return extra.has(COST_FROM_ITEMS) && extra.get(COST_FROM_ITEMS).isJsonPrimitive()
				&& extra.get(COST_FROM_ITEMS).getAsBoolean();
	}

	public boolean surprise() {
		return JudgeText.requestKey(request).isEmpty();
	}

	public JudgeRequest withExtra(JsonObject replaced) {
		return new JudgeRequest(host, stationKey, stationName, station, items, itemsKey, request, requester, replaced, inputs);
	}

	public JudgeRequest withStation(JsonObject replaced) {
		return new JudgeRequest(host, stationKey, stationName, replaced, items, itemsKey, request, requester, extra, inputs);
	}
}
