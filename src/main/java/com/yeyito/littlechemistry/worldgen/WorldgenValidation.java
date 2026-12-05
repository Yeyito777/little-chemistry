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
 * dimension, and generated-content reference resolves, structure palettes parse, per-frame-drawn blocks stay within
 * budget, and a natural-form slot is free. Problems are reported together through {@link ValidationProblems}.
 */
public final class WorldgenValidation {
	/** Generated blocks drawn per frame (not natural forms) one structure may place. */
	public static final int MAX_RENDERED_STRUCTURE_BLOCKS = 64;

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
		for (DynamicPlantPatch patch : spec.patches()) {
			blocks(patch.on(), "Patch on");
			biomes(patch.where(), "Patch");
		}
		if (spec.growth() != null) blocks(spec.growth().soil(), "Growth soil");
		for (DynamicStructureTemplate structure : spec.structures()) {
			String subject = "Structure '" + structure.id() + "'";
			biomes(structure.where(), subject);
			Map<String, Boolean> rendered = new HashMap<>();
			int containers = 0;
			for (Map.Entry<String, String> entry : structure.palette().entrySet()) {
				String reference = entry.getValue();
				String what = subject + " palette '" + entry.getKey() + "'";
				rendered.put(entry.getKey(), perFrame(reference, generated, type, ownPool, byName, what));
				BlockState state = vanilla(reference, what);
				if (state != null && state.hasBlockEntity()
						&& net.minecraft.world.Container.class.isAssignableFrom(blockEntityClass(state))) {
					containers += structure.count(entry.getKey().charAt(0));
				}
			}
			if (structure.foundation() != null) {
				perFrame(structure.foundation(), generated, type, ownPool, byName, subject + " foundation");
				vanilla(structure.foundation(), subject + " foundation");
			}
			int drawn = 0;
			for (Map.Entry<String, Boolean> entry : rendered.entrySet()) {
				if (entry.getValue()) drawn += structure.count(entry.getKey().charAt(0));
			}
			if (drawn > MAX_RENDERED_STRUCTURE_BLOCKS) {
				ValidationProblems.report(subject + " places " + drawn + " generated blocks drawn per frame (limit "
						+ MAX_RENDERED_STRUCTURE_BLOCKS + "); use full_cube/cross blocks with natural rules, or vanilla blocks");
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

	/** Whether a palette entry is a generated block drawn per frame; reports references that cannot be placed. */
	private static boolean perFrame(String reference, GeneratedContentSpec generated, DynamicContentType type,
			@Nullable NaturalPool ownPool, Map<String, DynamicContentDefinition> byName, String what) {
		if (reference.equals("self")) {
			if (type != DynamicContentType.BLOCK || generated.block() == null) return false; // Reported by the spec itself.
			if (generated.block().assembly() != null) {
				ValidationProblems.report(what + ": a multi-block assembly cannot be placed by a structure");
				return false;
			}
			boolean natural = ownPool != null && generated.worldgen().needsSlot(type, generated.block(),
					generated.workstation() != null || generated.storage() != null);
			return !natural;
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = byName.get(reference.substring("content:".length()));
			if (target == null) {
				ValidationProblems.report(what + ": no generated content named " + reference.substring("content:".length()));
				return false;
			}
			if (target.type() != DynamicContentType.BLOCK || target.block() == null) {
				ValidationProblems.report(what + ": " + reference + " is not a block");
				return false;
			}
			if (target.block().assembly() != null) {
				ValidationProblems.report(what + ": " + reference + " is a multi-block assembly");
				return false;
			}
			return NaturalSlots.pool(target) == null;
		}
		return false;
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
