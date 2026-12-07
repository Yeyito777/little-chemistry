package com.yeyito.littlechemistry.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One plain line per natural-occurrence rule, for the AI's description of existing content. */
public final class WorldgenDescription {
	private WorldgenDescription() {
	}

	public static List<String> lines(DynamicWorldgenSpec spec) {
		List<String> lines = new ArrayList<>();
		for (DynamicOreVein ore : spec.ores()) {
			lines.add(String.format(Locale.ROOT, "ore: %d-block veins x %.2f per chunk at y %d..%d in %s (%s)", ore.size(),
					ore.veinsPerChunk(), ore.minY(), ore.maxY(), String.join(" ", ore.replaces()), where(ore.where())));
		}
		for (DynamicPlantPatch patch : spec.patches()) {
			lines.add(String.format(Locale.ROOT, "patch: %s, %.3f patches x %d tries per chunk on %s (%s)",
					patch.placement().name().toLowerCase(Locale.ROOT), patch.patchesPerChunk(), patch.tries(),
					String.join(" ", patch.on()), where(patch.where())));
		}
		if (spec.growth() != null) {
			DynamicGrowthSpec growth = spec.growth();
			lines.add(String.format(Locale.ROOT, "grows: %d young stages, %.1f min per stage, light %d+, on %s%s%s",
					growth.stages().size(), growth.minutesPerStage(), growth.minLight(), String.join(" ", growth.soil()),
					growth.bonemeal() ? ", bone meal" : "", growth.matureStructure() == null ? "" : ", grows into "
							+ growth.matureStructure()));
			DynamicTreeSpec tree = growth.tree();
			if (tree != null) {
				lines.add(String.format(Locale.ROOT, "grows into a tree: %s trunk %d-%d tall, %s canopy radius %d, own leaves%s",
						tree.trunk(), tree.minHeight(), tree.maxHeight(), tree.canopy().serializedName(), tree.radius(),
						tree.fruit() == null ? "" : String.format(Locale.ROOT, " bearing %s (%.0f%% of leaves, ~%.0f min to ripen)",
								tree.fruit().item(), tree.fruit().bearing() * 100, tree.fruit().minutesToRipen())));
			}
		}
		for (DynamicStructureTemplate structure : spec.structures()) {
			lines.add(String.format(Locale.ROOT, "structure %s: %dx%dx%d %s, one per %d chunks (%s)", structure.id(),
					structure.sizeX(), structure.sizeY(), structure.sizeZ(),
					structure.placement().name().toLowerCase(Locale.ROOT), structure.rarity(), where(structure.where())));
		}
		for (DynamicMobSpawn spawn : spec.spawns()) {
			lines.add(String.format(Locale.ROOT, "spawns: %s, weight %d, groups %d-%d, light %d-%d, %s (%s)",
					spawn.placement().name().toLowerCase(Locale.ROOT), spawn.weight(), spawn.minGroup(), spawn.maxGroup(),
					spawn.minLight(), spawn.maxLight(), spawn.time().name().toLowerCase(Locale.ROOT), where(spawn.where())));
		}
		return lines;
	}

	private static String where(DynamicBiomeFilter filter) {
		String text = String.join(" ", filter.dimensions());
		if (!filter.biomes().isEmpty()) text += " in " + String.join(" ", filter.biomes());
		if (!filter.excluded().isEmpty()) text += " except " + String.join(" ", filter.excluded());
		return text;
	}
}
