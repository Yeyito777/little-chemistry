package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * Breeding like vanilla animals: feeding two adults one of {@code items} each puts them in love; they meet and make
 * {@code litter} babies of the same invention that render and collide at {@code babyScale}, follow their parents, and
 * grow up in {@code growSeconds} (feeding a baby speeds it up by 10%). Parents wait {@code cooldownSeconds} before
 * breeding again. Babies of tamed parents belong to the same owner. Naturally spawned groups are sometimes babies.
 * Vanilla: cow 1200 s growth, 300 s cooldown, scale 0.5.
 */
public record DynamicBreedingSpec(List<DynamicItemMatcher> items, double babyScale, int growSeconds,
		int cooldownSeconds, int litter) {
	public DynamicBreedingSpec {
		items = List.copyOf(items == null ? List.of() : items);
		if (items.isEmpty() || items.size() > 8) ValidationProblems.report("Breeding needs 1-8 item keys");
		if (!Double.isFinite(babyScale) || babyScale < 0.2 || babyScale > 1.0) ValidationProblems.report("babyScale must be 0.2-1");
		if (growSeconds < 10 || growSeconds > 7200) ValidationProblems.report("growSeconds must be 10-7200");
		if (cooldownSeconds < 0 || cooldownSeconds > 7200) ValidationProblems.report("cooldownSeconds must be 0-7200");
		if (litter < 1 || litter > 4) ValidationProblems.report("litter must be 1-4");
	}

	/** Vanilla timing: babies at half size growing up in 20 minutes, 5 minute cooldown, one baby. */
	public static DynamicBreedingSpec of(String... items) {
		return new DynamicBreedingSpec(DynamicItemMatcher.parseAll(List.of(items), "Breeding", 8), 0.5, 1200, 300, 1);
	}

	public DynamicBreedingSpec withBabies(double scale, int growSecondsValue, int litterValue) {
		return new DynamicBreedingSpec(items, scale, growSecondsValue, cooldownSeconds, litterValue);
	}

	public DynamicBreedingSpec withCooldown(int seconds) {
		return new DynamicBreedingSpec(items, babyScale, growSeconds, seconds, litter);
	}
}
