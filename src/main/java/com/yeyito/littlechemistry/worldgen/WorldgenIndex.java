package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs.BiomeMatcher;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Immutable compiled form of every natural occurrence in the catalog, rebuilt on each catalog change and read by
 * world-generation threads without locks. A rule whose references no longer resolve (a deleted generated block in a
 * structure palette, an unknown vanilla id) is dropped with a warning instead of failing generation.
 */
public record WorldgenIndex(List<Ore> ores, List<Patch> surfacePatches, List<Patch> undergroundPatches,
		List<Structure> surfaceStructures, List<Structure> undergroundStructures, List<Spawn> spawns,
		Map<String, Structure> structuresByKey, Map<Integer, Predicate<BlockState>> plantSupport) {
	public static final WorldgenIndex EMPTY = new WorldgenIndex(List.of(), List.of(), List.of(), List.of(), List.of(),
			List.of(), Map.of(), Map.of());

	public record Ore(DynamicContentDefinition definition, int index, DynamicOreVein vein, Predicate<BlockState> replaces,
			BiomeMatcher where, WorldgenBlocks.Source block) {
	}

	public record Patch(DynamicContentDefinition definition, int index, DynamicPlantPatch patch, Predicate<BlockState> on,
			BiomeMatcher where, WorldgenBlocks.Source block) {
	}

	public record Structure(DynamicContentDefinition definition, int index, DynamicStructureTemplate template,
			WorldgenBlocks.Template resolved, BiomeMatcher where) {
	}

	public record Spawn(DynamicContentDefinition definition, DynamicMobSpawn rule, BiomeMatcher where) {
	}

	public static String structureKey(String definition, String structure) {
		return definition + "/" + structure;
	}

	public static WorldgenIndex build(List<DynamicContentDefinition> definitions) {
		List<Ore> ores = new ArrayList<>();
		List<Patch> surface = new ArrayList<>();
		List<Patch> underground = new ArrayList<>();
		List<Structure> surfaceStructures = new ArrayList<>();
		List<Structure> undergroundStructures = new ArrayList<>();
		List<Spawn> spawns = new ArrayList<>();
		Map<String, Structure> byKey = new HashMap<>();
		Map<Integer, Predicate<BlockState>> plantSupport = new HashMap<>();
		Map<String, DynamicContentDefinition> byName = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) byName.put(definition.name(), definition);
		for (DynamicContentDefinition definition : definitions) {
			DynamicWorldgenSpec spec = definition.worldgen();
			if (spec == null) continue;
			try {
				WorldgenBlocks.Source self = definition.type() == DynamicContentType.BLOCK ? WorldgenBlocks.source(definition) : null;
				for (int index = 0; index < spec.ores().size(); index++) {
					DynamicOreVein vein = spec.ores().get(index);
					ores.add(new Ore(definition, index, vein, WorldgenRefs.blocks(vein.replaces()), BiomeMatcher.of(vein.where()), self));
				}
				List<Predicate<BlockState>> supports = new ArrayList<>();
				for (int index = 0; index < spec.patches().size(); index++) {
					DynamicPlantPatch patch = spec.patches().get(index);
					Predicate<BlockState> on = WorldgenRefs.blocks(patch.on());
					supports.add(on);
					Patch compiled = new Patch(definition, index, patch, on, BiomeMatcher.of(patch.where()), self);
					(patch.placement() == DynamicNaturalPlacement.SURFACE || patch.placement() == DynamicNaturalPlacement.UNDERWATER
							? surface : underground).add(compiled);
				}
				if (spec.slot() >= 0 && NaturalSlots.pool(definition) == NaturalPool.PLANT) {
					Predicate<BlockState> support = spec.growth() != null ? WorldgenRefs.blocks(spec.growth().soil())
							: supports.stream().reduce(Predicate::or).orElse(state -> true);
					plantSupport.put(spec.slot(), support);
				}
				for (int index = 0; index < spec.structures().size(); index++) {
					DynamicStructureTemplate template = spec.structures().get(index);
					try {
						Structure compiled = new Structure(definition, index, template,
								WorldgenBlocks.template(definition, template, byName), BiomeMatcher.of(template.where()));
						byKey.put(structureKey(definition.name(), template.id()), compiled);
						(template.placement() == DynamicStructurePlacement.UNDERGROUND ? undergroundStructures : surfaceStructures)
								.add(compiled);
					} catch (RuntimeException unresolved) {
						LittleChemistry.LOGGER.warn("Natural structure {} of {} is not placed: {}", template.id(),
								definition.name(), unresolved.getMessage());
					}
				}
				for (DynamicMobSpawn rule : spec.spawns()) spawns.add(new Spawn(definition, rule, BiomeMatcher.of(rule.where())));
			} catch (RuntimeException unresolved) {
				LittleChemistry.LOGGER.warn("Natural occurrence of {} is not placed: {}", definition.name(), unresolved.getMessage());
			}
		}
		com.yeyito.littlechemistry.dimension.RealmWorldgen.add(definitions, byName, ores, surface, underground, spawns);
		return new WorldgenIndex(List.copyOf(ores), List.copyOf(surface), List.copyOf(underground),
				List.copyOf(surfaceStructures), List.copyOf(undergroundStructures), List.copyOf(spawns), Map.copyOf(byKey),
				Map.copyOf(plantSupport));
	}

	public @Nullable Structure structure(String definition, String structure) {
		return structuresByKey.get(structureKey(definition, structure));
	}

	public boolean isEmpty() {
		return ores.isEmpty() && surfacePatches.isEmpty() && undergroundPatches.isEmpty() && surfaceStructures.isEmpty()
				&& undergroundStructures.isEmpty() && spawns.isEmpty();
	}

	/** Used by tests and previews when no catalog is live. */
	static WorldgenIndex current() {
		return build(DynamicContentCatalog.definitions());
	}
}
