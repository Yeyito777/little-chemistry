package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * Makes a generated mob a pet. Using one of {@code items} (ids, {@code #tags}, or {@code little_chemistry:<name>}) on
 * it tames it with {@code chance} per item (hearts, else smoke) and records the player as its owner, which survives
 * saving, restarts, and packing it up. Untamed it is tempted by the items. A tamed pet follows its owner, teleports to
 * them when left behind, never hurts them or their other pets, ignores their hits unless they sneak, defends them
 * (unless passive), and never despawns. The owner right-clicks it with anything other than its items (sneak-right-click
 * on a mount) to cycle its command: follow, then sit (when {@code sits}), then guard (when {@code guards}: it stays near
 * that spot and attacks hostile mobs within 16 blocks; neutral or hostile only).
 */
public record DynamicTamingSpec(List<DynamicItemMatcher> items, double chance, boolean sits, boolean guards) {
	public DynamicTamingSpec {
		items = List.copyOf(items == null ? List.of() : items);
		if (items.isEmpty() || items.size() > 8) ValidationProblems.report("Taming needs 1-8 item keys");
		if (!Double.isFinite(chance) || chance <= 0.0 || chance > 1.0) ValidationProblems.report("Taming chance must be in (0, 1]");
	}

	/** Tamed with {@code chance} per item; can sit, no guard mode. */
	public static DynamicTamingSpec of(double chance, String... items) {
		return new DynamicTamingSpec(DynamicItemMatcher.parseAll(List.of(items), "Taming", 8), chance, true, false);
	}

	public DynamicTamingSpec withCommands(boolean canSit, boolean canGuard) {
		return new DynamicTamingSpec(items, chance, canSit, canGuard);
	}
}
