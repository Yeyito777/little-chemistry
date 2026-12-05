package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.worldgen.DynamicBiomeFilter;
import com.yeyito.littlechemistry.worldgen.DynamicMobSpawn;
import com.yeyito.littlechemistry.worldgen.DynamicNaturalPlacement;
import com.yeyito.littlechemistry.worldgen.DynamicOreVein;
import com.yeyito.littlechemistry.worldgen.DynamicPlantPatch;
import com.yeyito.littlechemistry.worldgen.DynamicSpawnPlacement;
import com.yeyito.littlechemistry.worldgen.DynamicSpawnTime;
import com.yeyito.littlechemistry.worldgen.WorldgenBlocks;
import com.yeyito.littlechemistry.worldgen.WorldgenIndex;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Realm features and invented realm mobs compiled into the natural-generation index: each realm's ore veins and patches
 * become rules limited to the realm's level (so the invented-feature steps already present in every biome, including
 * the realm carriers, place them), and generated mobs in its spawn list become natural spawn rules there. Vanilla mobs
 * spawn through the realm biomes' own spawn lists.
 */
public final class RealmWorldgen {
	/** Feature indexes start here so realm rules never share an index with the owner's own worldgen rules. */
	static final int INDEX_BASE = 100;

	private RealmWorldgen() {
	}

	public static DynamicBiomeFilter filter(String realm) {
		return new DynamicBiomeFilter(List.of(RealmDefinitions.levelKey(realm).identifier().toString()), List.of(), List.of());
	}

	/** Adds every realm's features and generated mobs to the lists being built by {@link WorldgenIndex#build}. */
	public static void add(List<DynamicContentDefinition> definitions, Map<String, DynamicContentDefinition> byName,
			List<WorldgenIndex.Ore> ores, List<WorldgenIndex.Patch> surface, List<WorldgenIndex.Patch> underground,
			List<WorldgenIndex.Spawn> spawns) {
		for (DynamicContentDefinition definition : definitions) {
			DynamicDimensionSpec spec = definition.dimension();
			if (spec == null || spec.slot() < 0) continue;
			WorldgenRefs.BiomeMatcher where = WorldgenRefs.BiomeMatcher.of(filter(definition.name()));
			for (int index = 0; index < spec.features().size(); index++) {
				DynamicRealmFeature feature = spec.features().get(index);
				try {
					WorldgenBlocks.Source block = RealmBuilder.placeable(feature.block(), definition, byName, "realm feature");
					if (feature.ore() != null) {
						DynamicOreVein vein = feature.ore();
						ores.add(new WorldgenIndex.Ore(definition, INDEX_BASE + index, vein, replaces(vein, spec, definition, byName),
								where, block));
					} else {
						DynamicPlantPatch patch = feature.patch();
						WorldgenIndex.Patch compiled = new WorldgenIndex.Patch(definition, INDEX_BASE + index, patch,
								on(patch, spec, definition, byName), where, block);
						(patch.placement() == DynamicNaturalPlacement.SURFACE || patch.placement() == DynamicNaturalPlacement.UNDERWATER
								? surface : underground).add(compiled);
					}
				} catch (RuntimeException unresolved) {
					LittleChemistry.LOGGER.warn("Realm {} feature {} is not placed: {}", definition.name(), feature.block(),
							unresolved.getMessage());
				}
			}
			for (DynamicRealmMob mob : spec.mobs()) {
				if (!mob.generated()) continue;
				DynamicContentDefinition target = mob.entity().equals("self") ? definition
						: byName.get(mob.entity().substring("content:".length()));
				if (target == null || target.type() != DynamicContentType.ENTITY) {
					LittleChemistry.LOGGER.warn("Realm {} mob {} is not a generated entity", definition.name(), mob.entity());
					continue;
				}
				spawns.add(new WorldgenIndex.Spawn(target, spawnRule(spec, mob, definition.name()), where));
			}
		}
	}

	static DynamicMobSpawn spawnRule(DynamicDimensionSpec spec, DynamicRealmMob mob, String realm) {
		boolean enclosed = !spec.sky().skylight();
		return new DynamicMobSpawn(enclosed ? DynamicSpawnPlacement.CAVE : DynamicSpawnPlacement.SURFACE, mob.weight(),
				mob.minGroup(), mob.maxGroup(), 0, 15, DynamicSpawnTime.ANY, -64, 320, 4, filter(realm));
	}

	/** An ore at the default replace list also replaces the realm's own stone and deep rock. */
	private static Predicate<BlockState> replaces(DynamicOreVein vein, DynamicDimensionSpec spec, DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> byName) {
		Predicate<BlockState> listed = WorldgenRefs.blocks(vein.replaces());
		if (!vein.replaces().equals(DynamicOreVein.STONE)) return listed;
		return listed.or(rock(spec, owner, byName));
	}

	private static Predicate<BlockState> on(DynamicPlantPatch patch, DynamicDimensionSpec spec, DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> byName) {
		Predicate<BlockState> listed = WorldgenRefs.blocks(patch.on());
		List<BlockState> surfaces = new ArrayList<>();
		for (DynamicRealmBiome biome : spec.biomes()) {
			for (String reference : List.of(biome.top(), biome.filler())) {
				try {
					surfaces.add(RealmBuilder.terrainState(reference, owner, byName, "surface"));
				} catch (RuntimeException ignored) {
					// Reported by verify; a surface that does not resolve just adds nothing here.
				}
			}
		}
		Predicate<BlockState> realm = rock(spec, owner, byName);
		return listed.or(realm).or(state -> {
			for (BlockState surface : surfaces) if (state.getBlock() == surface.getBlock()) return true;
			return false;
		});
	}

	private static Predicate<BlockState> rock(DynamicDimensionSpec spec, DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> byName) {
		List<BlockState> rock = new ArrayList<>();
		rock.add(RealmBuilder.terrainState(spec.terrain().stone(), owner, byName, "stone"));
		if (spec.terrain().deep() != null) rock.add(RealmBuilder.terrainState(spec.terrain().deep(), owner, byName, "deep"));
		return state -> {
			for (BlockState candidate : rock) if (state.getBlock() == candidate.getBlock()) return true;
			return false;
		};
	}
}
