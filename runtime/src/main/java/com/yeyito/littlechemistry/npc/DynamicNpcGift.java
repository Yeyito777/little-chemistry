package com.yeyito.littlechemistry.npc;

/**
 * Something a talking NPC may hand out for free when it chooses to (a loaf for a hungry traveller, a map, a sample).
 * The server caps every gift: at most {@code maxPerGift} at once and {@code perPlayerPerDay} per player per in-game
 * day, whatever the NPC model asks for.
 */
public record DynamicNpcGift(String item, int maxPerGift, int perPlayerPerDay) {
	public DynamicNpcGift {
		item = new DynamicNpcStack(item, 1).item();
		if (maxPerGift < 1 || maxPerGift > 16) {
			throw new IllegalArgumentException("NPC gift " + item + " maxPerGift must be 1..16");
		}
		if (perPlayerPerDay < 1 || perPlayerPerDay > 64 || perPlayerPerDay < maxPerGift) {
			throw new IllegalArgumentException("NPC gift " + item + " perPlayerPerDay must be maxPerGift..64");
		}
	}

	public static DynamicNpcGift of(String item, int maxPerGift, int perPlayerPerDay) {
		return new DynamicNpcGift(item, maxPerGift, perPlayerPerDay);
	}

	public String describe() {
		return item + " (up to " + maxPerGift + " at once, " + perPlayerPerDay + " per player per day)";
	}
}
