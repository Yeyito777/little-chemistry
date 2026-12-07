package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code verify}'s checks of a natural-occurrence spec against the running game: every block, item, biome, tag,
 * dimension, and generated-content reference resolves, structure palettes parse, placed generated blocks stay within
 * their budget ({@link PlacedBlockCost}), and a natural-form slot is free. Problems are reported together through {@link ValidationProblems}.
 */
public final class WorldgenValidation {

	private WorldgenValidation() {
	}

	public static void validate(GeneratedContentSpec generated, DynamicContentType type,
			Collection<DynamicContentDefinition> catalog) {
		DynamicWorldgenSpec spec = generated.worldgen();
		if (spec == null) return;
		Map<String, DynamicContentDefinition> byName = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) byName.put(definition.name(), definition);
		boolean ownStorage = generated.workstation() != null || generated.storage() != null;
		NaturalPool ownPool = type == DynamicContentType.BLOCK ? DynamicWorldgenSpec.poolFor(generated.block(), ownStorage) : null;

		for (DynamicOreVein ore : spec.ores()) {
			blocks(ore.replaces(), "Ore replaces");
			biomes(ore.where(), "Ore vein");
		}
		String ownCost = type == DynamicContentType.BLOCK && generated.block() != null && ownPool == null
				? PlacedBlockCost.expensive(generated) : null;
		int ownElements = PlacedBlockCost.elements(generated.blockModel());
		for (DynamicPlantPatch patch : spec.patches()) {
			blocks(patch.on(), "Patch on");
			biomes(patch.where(), "Patch");
			if (type != DynamicContentType.BLOCK || generated.block() == null || ownPool != null) continue;
			float limit = PlacedBlockCost.maxPatchBlocksPerChunk(ownCost, ownElements);
			if (patch.blocksPerChunk() > limit) {
				ValidationProblems.report(String.format(java.util.Locale.ROOT, "Patch adds %.1f blocks per chunk "
						+ "(patchesPerChunk x tries); this block may add at most %.1f because %s. %s", patch.blocksPerChunk(),
						limit, ownCost != null ? ownCost : "its static model has " + ownElements + " elements (a chunk's "
								+ "patches may add " + PlacedBlockCost.MAX_BAKED_ELEMENTS_PER_CHUNK + " elements, at most "
								+ (int) PlacedBlockCost.MAX_BAKED_BLOCKS_PER_CHUNK + " blocks)",
						"Use shape full_cube or cross for dense patches"));
			}
		}
		if (spec.growth() != null) blocks(spec.growth().soil(), "Growth soil");
		DynamicTreeSpec tree = spec.growth() == null ? null : spec.growth().tree();
		if (tree != null) {
			if (tree.trunk().equals("self")) {
				ValidationProblems.report("Tree trunk: name a log (minecraft:oak_log) or content:<name> of an existing block; "
						+ "the sapling itself cannot be the trunk");
			} else {
				placed(tree.trunk(), generated, type, ownPool, byName, "Tree trunk");
				BlockState trunk = vanilla(tree.trunk(), "Tree trunk");
				if (trunk != null && (trunk.isAir() || !trunk.getFluidState().isEmpty() || trunk.hasBlockEntity())) {
					ValidationProblems.report("Tree trunk " + tree.trunk() + " must be a plain solid block such as a log");
				}
			}
			if (tree.fruit() != null && tree.fruit().item().equals("self")) {
				ValidationProblems.report("Tree fruit: name the fruit item (minecraft:apple or content:<name>), not self");
			} else if (tree.fruit() != null) {
				item(tree.fruit().item(), byName, "Tree fruit");
			}
		}
		for (DynamicStructureTemplate structure : spec.structures()) {
			String subject = "Structure '" + structure.id() + "'";
			biomes(structure.where(), subject);
			Map<String, Placed> rendered = new HashMap<>();
			int containers = 0;
			for (Map.Entry<String, String> entry : structure.palette().entrySet()) {
				String reference = entry.getValue();
				String what = subject + " palette '" + entry.getKey() + "'";
				rendered.put(entry.getKey(), placed(reference, generated, type, ownPool, byName, what));
				BlockState state = vanilla(reference, what);
				if (state != null && state.hasBlockEntity()
						&& net.minecraft.world.Container.class.isAssignableFrom(blockEntityClass(state))) {
					containers += structure.count(entry.getKey().charAt(0));
				}
			}
			if (structure.foundation() != null) {
				placed(structure.foundation(), generated, type, ownPool, byName, subject + " foundation");
				vanilla(structure.foundation(), subject + " foundation");
			}
			int drawn = 0;
			int placed = 0;
			for (Map.Entry<String, Placed> entry : rendered.entrySet()) {
				int count = structure.count(entry.getKey().charAt(0));
				if (entry.getValue() == Placed.PER_FRAME) drawn += count;
				if (entry.getValue() != Placed.NONE) placed += count;
			}
			if (drawn > PlacedBlockCost.MAX_PER_FRAME_STRUCTURE_BLOCKS) {
				ValidationProblems.report(subject + " places " + drawn + " generated blocks that are drawn every frame or "
						+ "tick (rigs, glow layers, visible tanks, overhanging models, blockTick behaviors; limit "
						+ PlacedBlockCost.MAX_PER_FRAME_STRUCTURE_BLOCKS + "); use static blocks, full_cube/cross blocks "
						+ "with natural rules, or vanilla blocks");
			}
			if (placed > PlacedBlockCost.MAX_STRUCTURE_BLOCKS) {
				ValidationProblems.report(subject + " places " + placed + " generated block entities (limit "
						+ PlacedBlockCost.MAX_STRUCTURE_BLOCKS + "); use full_cube/cross blocks with natural rules, or "
						+ "vanilla blocks");
			}
			if (containers > DynamicStructureTemplate.MAX_CONTAINERS) {
				ValidationProblems.report(subject + " has " + containers + " containers; at most "
						+ DynamicStructureTemplate.MAX_CONTAINERS);
			}
			if (!structure.loot().isEmpty() && containers == 0) {
				ValidationProblems.report(subject + " has loot but no chest or barrel to put it in");
			}
			for (DynamicStructureLoot loot : structure.loot()) item(loot.item(), byName, subject + " loot");
		}
		if (spec.needsSlot(type, generated.block(), ownStorage)) {
			NaturalPool pool = DynamicWorldgenSpec.poolFor(generated.block(), ownStorage);
			if (NaturalSlots.free(pool, catalog) <= 0) {
				ValidationProblems.report("This world already holds " + DynamicWorldgenSpec.SLOTS + " natural "
						+ (pool == NaturalPool.CUBE ? "ores/rocks" : "plants") + "; no natural-form slot is free");
			}
		}
	}

	/** How a palette entry is placed: not a generated block entity, a static one, or one drawn/ticked every frame. */
	enum Placed { NONE, STATIC, PER_FRAME }

	/** What a palette entry costs once placed; reports references that cannot be placed. */
	private static Placed placed(String reference, GeneratedContentSpec generated, DynamicContentType type,
			@Nullable NaturalPool ownPool, Map<String, DynamicContentDefinition> byName, String what) {
		if (reference.equals("self")) {
			if (type != DynamicContentType.BLOCK || generated.block() == null) return Placed.NONE; // Reported by the spec.
			if (generated.block().assembly() != null) {
				ValidationProblems.report(what + ": a multi-block assembly cannot be placed by a structure");
				return Placed.NONE;
			}
			boolean natural = ownPool != null && generated.worldgen().needsSlot(type, generated.block(),
					generated.workstation() != null || generated.storage() != null);
			if (natural) return Placed.NONE;
			return PlacedBlockCost.expensive(generated) != null ? Placed.PER_FRAME : Placed.STATIC;
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = byName.get(reference.substring("content:".length()));
			if (target == null) {
				ValidationProblems.report(what + ": no generated content named " + reference.substring("content:".length()));
				return Placed.NONE;
			}
			if (target.type() != DynamicContentType.BLOCK || target.block() == null) {
				ValidationProblems.report(what + ": " + reference + " is not a block");
				return Placed.NONE;
			}
			if (target.block().assembly() != null) {
				ValidationProblems.report(what + ": " + reference + " is a multi-block assembly");
				return Placed.NONE;
			}
			if (NaturalSlots.pool(target) != null) return Placed.NONE;
			return PlacedBlockCost.expensive(target) != null ? Placed.PER_FRAME : Placed.STATIC;
		}
		return Placed.NONE;
	}

	private static @Nullable BlockState vanilla(String reference, String what) {
		if (reference.equals("self") || reference.startsWith("content:")) return null;
		try {
			return WorldgenRefs.state(reference);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
			return null;
		}
	}

	private static Class<?> blockEntityClass(BlockState state) {
		var entity = state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block
				? block.newBlockEntity(net.minecraft.core.BlockPos.ZERO, state) : null;
		return entity == null ? Object.class : entity.getClass();
	}

	private static void item(String reference, Map<String, DynamicContentDefinition> byName, String what) {
		if (reference.equals("self")) return;
		if (reference.startsWith("content:")) {
			if (!byName.containsKey(reference.substring("content:".length()))) {
				ValidationProblems.report(what + ": no generated content named " + reference.substring("content:".length()));
			}
			return;
		}
		try {
			WorldgenRefs.item(reference);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
		}
	}

	private static void blocks(List<String> references, String what) {
		try {
			WorldgenRefs.blocks(references);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
		}
		for (String tag : WorldgenRefs.unknownBlockTags(references)) ValidationProblems.report(what + ": unknown block tag " + tag);
	}

	private static void biomes(DynamicBiomeFilter filter, String what) {
		MinecraftServer server = NaturalWorldgen.server();
		if (server == null) return; // Tests and offline previews have no dynamic registries.
		if (!filter.anyDimension()) {
			for (String dimension : filter.dimensions()) {
				boolean exists = false;
				for (var level : server.getAllLevels()) exists |= level.dimension().identifier().toString().equals(dimension);
				exists |= com.yeyito.littlechemistry.dimension.RealmDefinitions.knownRealm(dimension);
				if (!exists) ValidationProblems.report(what + ": unknown dimension " + dimension);
			}
		}
		Registry<Biome> registry = server.registryAccess().lookupOrThrow(Registries.BIOME);
		for (List<String> list : List.of(filter.biomes(), filter.excluded())) {
			for (String reference : list) {
				if (reference.startsWith("#")) {
					TagKey<Biome> tag = TagKey.create(Registries.BIOME, Identifier.parse(reference.substring(1)));
					if (registry.get(tag).isEmpty()) ValidationProblems.report(what + ": unknown biome tag " + reference);
				} else if (!registry.containsKey(Identifier.parse(reference))) {
					ValidationProblems.report(what + ": unknown biome " + reference);
				}
			}
		}
	}
}
