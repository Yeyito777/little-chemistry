package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * One villager offer. {@code profession} is a vanilla profession ({@code minecraft:farmer}, {@code minecraft:librarian},
 * ...), {@code minecraft:wandering_trader}, {@code self} (this content's invented profession), or
 * {@code content:<name>} (another invention's profession). Villagers of that profession offer it from
 * {@code level} (1 novice .. 5 master) on; wandering traders offer it with probability {@code chance}.
 *
 * <p>Items are {@code self}, {@code content:<name>}, or a vanilla item id; {@code costB} is optional ("" for none).
 * Defaults follow vanilla: 12 uses before restocking (16 for raw materials, 3 for gear), xp 2/10/20/30/30 by level,
 * price multiplier 0.05 (0.2 for tools and armor).</p>
 */
public record DynamicTrade(String profession, int level, String cost, int costCount, String costB, int costBCount,
		String result, int resultCount, int maxUses, int xp, float priceMultiplier, float chance) {
	public static final String WANDERING_TRADER = "minecraft:wandering_trader";
	private static final int[] DEFAULT_XP = {2, 10, 20, 30, 30};

	public DynamicTrade {
		profession = ProgressionText.reference(profession, "Trade profession", false);
		ProgressionText.range(level, 1, 5, "Trade level");
		cost = ProgressionText.reference(cost, "Trade cost", false);
		ProgressionText.range(costCount, 1, 64, "Trade cost count");
		costB = costB == null ? "" : costB.strip();
		if (!costB.isEmpty()) {
			costB = ProgressionText.reference(costB, "Trade second cost", false);
			ProgressionText.range(costBCount, 1, 64, "Trade second cost count");
		}
		result = ProgressionText.reference(result, "Trade result", false);
		ProgressionText.range(resultCount, 1, 64, "Trade result count");
		ProgressionText.range(maxUses, 1, 64, "Trade maxUses");
		ProgressionText.range(xp, 0, 64, "Trade xp");
		if (!(priceMultiplier >= 0F && priceMultiplier <= 1F)) {
			ValidationProblems.report("Trade priceMultiplier must be 0..1 (vanilla 0.05, tools 0.2)");
		}
		ProgressionText.chance(chance, "Trade chance");
		if (cost.equals(result) && costB.isEmpty() && costCount == resultCount) {
			ValidationProblems.report("Trade gives back exactly what it costs");
		}
	}

	/** {@code costCount} of {@code cost} for {@code resultCount} of {@code result}. */
	public static DynamicTrade of(String profession, int level, String cost, int costCount, String result, int resultCount) {
		return new DynamicTrade(profession, level, cost, costCount, "", 0, result, resultCount, 12,
				DEFAULT_XP[Math.max(0, Math.min(4, level - 1))], 0.05F, 1F);
	}

	/** The villager sells {@code count} of {@code item} for {@code emeralds} emeralds. */
	public static DynamicTrade sell(String profession, int level, String item, int count, int emeralds) {
		return of(profession, level, "minecraft:emerald", emeralds, item, count);
	}

	/** The villager buys {@code count} of {@code item} and pays {@code emeralds} emeralds. */
	public static DynamicTrade buy(String profession, int level, String item, int count, int emeralds) {
		return of(profession, level, item, count, "minecraft:emerald", emeralds).withMaxUses(16);
	}

	public DynamicTrade withSecondCost(String item, int count) {
		return new DynamicTrade(profession, level, cost, costCount, item, count, result, resultCount, maxUses, xp,
				priceMultiplier, chance);
	}

	public DynamicTrade withMaxUses(int uses) {
		return new DynamicTrade(profession, level, cost, costCount, costB, costBCount, result, resultCount, uses, xp,
				priceMultiplier, chance);
	}

	public DynamicTrade withXp(int villagerXp) {
		return new DynamicTrade(profession, level, cost, costCount, costB, costBCount, result, resultCount, maxUses,
				villagerXp, priceMultiplier, chance);
	}

	public DynamicTrade withPriceMultiplier(float multiplier) {
		return new DynamicTrade(profession, level, cost, costCount, costB, costBCount, result, resultCount, maxUses, xp,
				multiplier, chance);
	}

	/** For wandering traders: the chance each trader carries this offer (decided once per trader). */
	public DynamicTrade withChance(float probability) {
		return new DynamicTrade(profession, level, cost, costCount, costB, costBCount, result, resultCount, maxUses, xp,
				priceMultiplier, probability);
	}

	public boolean wandering() {
		return profession.equals(WANDERING_TRADER);
	}
}
