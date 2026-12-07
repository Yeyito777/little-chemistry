package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A plant that grows through visual stages on random ticks, like wheat or a sapling. The block must have shape
 * {@code cross}; its own model texture is the mature stage, and {@code stages} are the younger ones in order. Placing
 * the block item plants it at stage 0; young stages drop the block item itself (the seed), the mature stage drops the
 * block's drop table. Bone meal advances it.
 *
 * @param stages          1-7 younger stages, each a 16x16 texture drawn as a cross like the block (binary alpha)
 * @param minutesPerStage average real minutes per stage at the default random tick speed (1.2-120; wheat about 5)
 * @param minLight        light level the plant needs to grow (0-15; crops 9)
 * @param soil            block ids or #tags it may be planted on and needs below it
 * @param bonemeal        whether bone meal advances it (1-2 stages per use)
 * @param matureStructure id of one of this definition's structures that replaces the plant when it would grow past
 *                        mature (a sapling growing into a tree), or null to just stay mature
 * @param tree            the tree a mature sapling grows into, with its own leaves (and fruit), or null; at most one of
 *                        {@code matureStructure} and {@code tree}
 */
public record DynamicGrowthSpec(List<DynamicTextureSpec> stages, float minutesPerStage, int minLight, List<String> soil,
		boolean bonemeal, @Nullable String matureStructure, @Nullable DynamicTreeSpec tree) {
	public static final int MAX_YOUNG_STAGES = 7;
	public static final List<String> DEFAULT_SOIL = List.of("minecraft:farmland", "#minecraft:dirt");
	/** Seconds between random ticks of one block at randomTickSpeed 3: 4096 / 3 ticks. */
	static final double SECONDS_PER_RANDOM_TICK = 4096.0 / 3.0 / 20.0;

	public DynamicGrowthSpec {
		stages = List.copyOf(stages == null ? List.of() : stages);
		soil = DynamicWorldgenText.blockRefs(soil == null || soil.isEmpty() ? DEFAULT_SOIL : soil, "soil", true);
		if (stages.isEmpty() || stages.size() > MAX_YOUNG_STAGES) {
			ValidationProblems.report("A growing plant has 1-" + MAX_YOUNG_STAGES + " younger stage textures");
		}
		for (DynamicTextureSpec stage : stages) stage.requireDimensions(16, 16);
		if (!(minutesPerStage >= 1.2F && minutesPerStage <= 120F)) ValidationProblems.report("Growth minutesPerStage must be 1.2-120");
		if (minLight < 0 || minLight > 15) ValidationProblems.report("Growth minLight must be 0-15");
		if (matureStructure != null && matureStructure.isBlank()) matureStructure = null;
		if (matureStructure != null && tree != null) ValidationProblems.report("A plant grows into a structure or a tree, not both");
	}

	public DynamicGrowthSpec(List<DynamicTextureSpec> stages, float minutesPerStage, int minLight, List<String> soil,
			boolean bonemeal, @Nullable String matureStructure) {
		this(stages, minutesPerStage, minLight, soil, bonemeal, matureStructure, null);
	}

	/** Grows on farmland or dirt in light 9+, bone meal works. */
	public static DynamicGrowthSpec of(List<DynamicTextureSpec> youngStages, float minutesPerStage) {
		return new DynamicGrowthSpec(youngStages, minutesPerStage, 9, DEFAULT_SOIL, true, null);
	}

	public DynamicGrowthSpec withLight(int value) {
		return new DynamicGrowthSpec(stages, minutesPerStage, value, soil, bonemeal, matureStructure, tree);
	}

	public DynamicGrowthSpec withSoil(String... value) {
		return new DynamicGrowthSpec(stages, minutesPerStage, minLight, List.of(value), bonemeal, matureStructure, tree);
	}

	public DynamicGrowthSpec withoutBonemeal() {
		return new DynamicGrowthSpec(stages, minutesPerStage, minLight, soil, false, matureStructure, tree);
	}

	/** When mature, the next growth step replaces the plant with this structure (from this definition). */
	public DynamicGrowthSpec growsInto(String structureId) {
		return new DynamicGrowthSpec(stages, minutesPerStage, minLight, soil, bonemeal, structureId, tree);
	}

	/**
	 * When mature, the next growth step (random tick or bone meal) grows this tree in its place: trunk, its own leaves
	 * and their fruit. Needs room like a vanilla sapling.
	 */
	public DynamicGrowthSpec growsIntoTree(DynamicTreeSpec value) {
		return new DynamicGrowthSpec(stages, minutesPerStage, minLight, soil, bonemeal, matureStructure, value);
	}

	/** Whether a mature plant still has a next step (a structure or a tree). */
	public boolean growsOn() {
		return matureStructure != null || tree != null;
	}

	/** Stages including the mature one. */
	public int stageCount() {
		return stages.size() + 1;
	}

	/** Chance that one random tick advances a stage. */
	public double chancePerRandomTick() {
		return Math.min(1.0, SECONDS_PER_RANDOM_TICK / (minutesPerStage * 60.0));
	}
}
