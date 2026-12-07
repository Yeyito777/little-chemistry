package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * Fruit a grown tree's own leaves bear (apples on an apple tree). A share of the leaves carries fruit; each bearing leaf
 * shows 1-3 fruit pictures drawn over the leaves texture as it ripens (blossom, green, ripe; the last is ripe) and
 * advances on random ticks and bone meal. Using a ripe leaf picks the fruit and it flowers again; breaking a ripe leaf
 * drops it too.
 *
 * @param item           the fruit: an item id ({@code minecraft:apple}) or {@code content:<name>} of existing content
 * @param stages         1-3 16x16 overlays drawn over the leaves texture (transparent pixels show the leaves), ripe last
 * @param minutesToRipen average real minutes from blossom to ripe at the default random tick speed (2-240)
 * @param bearing        share of the leaves that bear fruit (0.02-1)
 * @param minCount       fruit picked from one ripe leaf (1-8)
 * @param maxCount       (minCount-8)
 */
public record DynamicFruitSpec(String item, List<DynamicTextureSpec> stages, float minutesToRipen, float bearing,
		int minCount, int maxCount) {
	public static final int MAX_STAGES = 3;
	/** Values of {@link NaturalLeavesBlock#FRUIT}: 0 bears nothing, 1-3 ripen in turn, 3 is ripe. */
	public static final int RIPE = 3;

	public DynamicFruitSpec {
		item = item == null ? "" : item.strip();
		if (item.isEmpty()) ValidationProblems.report("Fruit needs an item id (minecraft:apple or content:<name>)");
		stages = List.copyOf(stages == null ? List.of() : stages);
		if (stages.isEmpty() || stages.size() > MAX_STAGES) {
			ValidationProblems.report("Fruit has 1-" + MAX_STAGES + " stage overlays (ripe last)");
		}
		for (DynamicTextureSpec stage : stages) stage.requireDimensions(16, 16);
		if (!(minutesToRipen >= 2F && minutesToRipen <= 240F)) ValidationProblems.report("Fruit minutesToRipen must be 2-240");
		if (!(bearing >= 0.02F && bearing <= 1F)) ValidationProblems.report("Fruit bearing must be 0.02-1");
		if (minCount < 1 || maxCount > 8 || minCount > maxCount) ValidationProblems.report("Fruit count must satisfy 1 <= min <= max <= 8");
	}

	/** One {@code item} per ripe leaf, ripening in about {@code minutesToRipen}, on a quarter of the leaves. */
	public static DynamicFruitSpec of(String item, List<DynamicTextureSpec> stages, float minutesToRipen) {
		return new DynamicFruitSpec(item, stages, minutesToRipen, 0.25F, 1, 1);
	}

	public DynamicFruitSpec withBearing(float share) {
		return new DynamicFruitSpec(item, stages, minutesToRipen, share, minCount, maxCount);
	}

	public DynamicFruitSpec withCount(int min, int max) {
		return new DynamicFruitSpec(item, stages, minutesToRipen, bearing, min, max);
	}

	/** The overlay for fruit stage 1-3, or -1 for none (fewer than three pictures leave the early stages bare). */
	public int overlayIndex(int fruitStage) {
		if (fruitStage <= 0) return -1;
		int index = stages.size() - 1 - (RIPE - Math.min(fruitStage, RIPE));
		return index < 0 ? -1 : index;
	}

	/** Chance that one random tick advances a bearing leaf a stage (three stages from blossom to ripe). */
	public double chancePerRandomTick() {
		return Math.min(1.0, DynamicGrowthSpec.SECONDS_PER_RANDOM_TICK / (minutesToRipen * 60.0 / (RIPE - 1)));
	}
}
