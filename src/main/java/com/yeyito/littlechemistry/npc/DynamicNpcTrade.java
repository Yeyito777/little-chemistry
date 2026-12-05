package com.yeyito.littlechemistry.npc;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One trade a talking NPC may offer: the player hands over {@code wants} and receives {@code gives}. The NPC can only
 * propose it; the player accepts it in the chat screen and the server checks the inventory and does the exchange.
 *
 * @param id       short id the NPC model names when it offers the trade ({@code [a-z][a-z0-9_]{0,23}})
 * @param wants    1..3 stacks the player pays
 * @param gives    1..3 stacks the player gets
 * @param perPlayer how many times each player may make this trade per in-game day (0 = unlimited)
 */
public record DynamicNpcTrade(String id, List<DynamicNpcStack> wants, List<DynamicNpcStack> gives, int perPlayer) {
	public static final int MAX_STACKS = 3;
	private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,23}");

	public DynamicNpcTrade {
		if (id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("NPC trade id '" + id + "' must match [a-z][a-z0-9_]{0,23}");
		}
		wants = wants == null ? List.of() : List.copyOf(wants);
		gives = gives == null ? List.of() : List.copyOf(gives);
		if (wants.isEmpty() || wants.size() > MAX_STACKS) {
			throw new IllegalArgumentException("NPC trade '" + id + "' must want 1.." + MAX_STACKS + " stacks");
		}
		if (gives.isEmpty() || gives.size() > MAX_STACKS) {
			throw new IllegalArgumentException("NPC trade '" + id + "' must give 1.." + MAX_STACKS + " stacks");
		}
		if (perPlayer < 0 || perPlayer > 64) {
			throw new IllegalArgumentException("NPC trade '" + id + "' perPlayer limit must be 0..64 (0 = unlimited)");
		}
	}

	/** A trade of one stack for one stack, unlimited. */
	public static DynamicNpcTrade of(String id, String wantItem, int wantCount, String giveItem, int giveCount) {
		return new DynamicNpcTrade(id, List.of(DynamicNpcStack.of(wantItem, wantCount)),
				List.of(DynamicNpcStack.of(giveItem, giveCount)), 0);
	}

	public DynamicNpcTrade alsoWants(String item, int count) {
		List<DynamicNpcStack> next = new ArrayList<>(wants);
		next.add(DynamicNpcStack.of(item, count));
		return new DynamicNpcTrade(id, next, gives, perPlayer);
	}

	public DynamicNpcTrade alsoGives(String item, int count) {
		List<DynamicNpcStack> next = new ArrayList<>(gives);
		next.add(DynamicNpcStack.of(item, count));
		return new DynamicNpcTrade(id, wants, next, perPlayer);
	}

	/** At most {@code times} trades per player per in-game day (0 = unlimited). */
	public DynamicNpcTrade withLimit(int times) {
		return new DynamicNpcTrade(id, wants, gives, times);
	}

	/** {@code sharpen: 3 minecraft:iron_ingot -> 1 minecraft:iron_sword (2 per player per day)}. */
	public String describe() {
		return id + ": " + String.join(" + ", wants.stream().map(DynamicNpcStack::describe).toList()) + " -> "
				+ String.join(" + ", gives.stream().map(DynamicNpcStack::describe).toList())
				+ (perPlayer > 0 ? " (" + perPlayer + " per player per day)" : "");
	}
}
