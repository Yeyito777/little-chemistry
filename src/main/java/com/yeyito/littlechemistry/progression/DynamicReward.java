package com.yeyito.littlechemistry.progression;

/** Items handed to a player as a reward: {@code item} is {@code self}, {@code content:<name>}, or a vanilla item id. */
public record DynamicReward(String item, int count) {
	public DynamicReward {
		item = ProgressionText.reference(item, "Reward item", false);
		ProgressionText.range(count, 1, 64 * 9, "Reward count");
	}

	public static DynamicReward of(String item, int count) {
		return new DynamicReward(item, count);
	}
}
