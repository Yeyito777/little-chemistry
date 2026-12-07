package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntityMovement;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * How a generated content occurs in the world on its own (see {@code reference/contracts/worldgen.md}). Every rule is
 * consulted live: chunks generated after the content is committed get it, chunks generated before stay as they were,
 * and deleting the content stops it.
 *
 * <p>Blocks with shape {@code full_cube} (ores, rocks, moss) and {@code cross} (flowers, crops, mushrooms) that occur
 * naturally appear as their natural form: a real terrain block bound to the definition through one of a fixed pool of
 * pre-registered carriers ({@link #slot()}), drawn by chunk meshing like vanilla blocks, so thousands cost nothing per
 * frame. Other shapes are placed as ordinary generated blocks: static ones bake into chunk meshes too, but each is a
 * block entity with a meshing cost that grows with its model, so they are budgeted lower ({@link PlacedBlockCost}).</p>
 *
 * @param slot             engine-assigned natural-form carrier; -1 in generated source
 * @param ores             up to 4 vein rules (full-cube blocks)
 * @param patches          up to 4 scattered patch rules (blocks)
 * @param growth           growth stages for a cross-shaped plant, or null
 * @param structures       up to 3 small structure templates (any content kind; blocks/loot may reference it)
 * @param spawns           up to 4 natural spawn rules (entities)
 * @param deepslateTexture 16x16 texture of the ore where a vein replaced deepslate or tuff, or null to reuse the block's
 * @param minExperience    experience dropped by mining the natural form without Silk Touch (0-20)
 * @param maxExperience    (minExperience-20)
 */
public record DynamicWorldgenSpec(int slot, List<DynamicOreVein> ores, List<DynamicPlantPatch> patches,
		@Nullable DynamicGrowthSpec growth, List<DynamicStructureTemplate> structures, List<DynamicMobSpawn> spawns,
		@Nullable DynamicTextureSpec deepslateTexture, int minExperience, int maxExperience) {
	/** Pre-registered natural-form carriers of each pool (cube and plant). */
	public static final int SLOTS = 48;
	/**
	 * Average blocks per chunk a patch rule may add for blocks placed as ordinary generated blocks (not a natural
	 * form). The model-aware budget ({@link PlacedBlockCost#maxPatchBlocksPerChunk}) is checked by {@code verify};
	 * this cap is what saved definitions must meet to load.
	 */
	public static final float MAX_PLACED_BLOCKS_PER_CHUNK = PlacedBlockCost.MAX_BAKED_BLOCKS_PER_CHUNK;
	public static final float MAX_NATURAL_PATCH_BLOCKS_PER_CHUNK = 128;

	public DynamicWorldgenSpec {
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Natural slot must be -1 (unassigned) or 0-" + (SLOTS - 1));
		ores = List.copyOf(ores == null ? List.of() : ores);
		patches = List.copyOf(patches == null ? List.of() : patches);
		structures = List.copyOf(structures == null ? List.of() : structures);
		spawns = List.copyOf(spawns == null ? List.of() : spawns);
		if (ores.size() > 4) ValidationProblems.report("At most 4 ore vein rules");
		if (patches.size() > 4) ValidationProblems.report("At most 4 patch rules");
		if (structures.size() > 3) ValidationProblems.report("At most 3 structure templates");
		if (spawns.size() > 4) ValidationProblems.report("At most 4 spawn rules");
		Set<String> ids = new HashSet<>();
		for (DynamicStructureTemplate structure : structures) {
			if (!ids.add(structure.id())) ValidationProblems.report("Two structures share the id " + structure.id());
		}
		if (growth != null && growth.matureStructure() != null && !ids.contains(growth.matureStructure())) {
			ValidationProblems.report("growsInto names structure '" + growth.matureStructure() + "', which this spec does not define");
		}
		if (deepslateTexture != null) deepslateTexture.requireDimensions(16, 16);
		if (minExperience < 0 || maxExperience > 20 || minExperience > maxExperience) {
			ValidationProblems.report("Experience must satisfy 0 <= min <= max <= 20");
		}
	}

	/** Nothing yet; add rules with the {@code with...} methods. */
	public static DynamicWorldgenSpec natural() {
		return new DynamicWorldgenSpec(-1, List.of(), List.of(), null, List.of(), List.of(), null, 0, 0);
	}

	public DynamicWorldgenSpec withOre(DynamicOreVein... value) {
		return new DynamicWorldgenSpec(slot, append(ores, value), patches, growth, structures, spawns, deepslateTexture,
				minExperience, maxExperience);
	}

	public DynamicWorldgenSpec withPatch(DynamicPlantPatch... value) {
		return new DynamicWorldgenSpec(slot, ores, append(patches, value), growth, structures, spawns, deepslateTexture,
				minExperience, maxExperience);
	}

	public DynamicWorldgenSpec withGrowth(DynamicGrowthSpec value) {
		return new DynamicWorldgenSpec(slot, ores, patches, value, structures, spawns, deepslateTexture, minExperience,
				maxExperience);
	}

	public DynamicWorldgenSpec withStructure(DynamicStructureTemplate... value) {
		return new DynamicWorldgenSpec(slot, ores, patches, growth, append(structures, value), spawns, deepslateTexture,
				minExperience, maxExperience);
	}

	public DynamicWorldgenSpec withSpawn(DynamicMobSpawn... value) {
		return new DynamicWorldgenSpec(slot, ores, patches, growth, structures, append(spawns, value), deepslateTexture,
				minExperience, maxExperience);
	}

	public DynamicWorldgenSpec withDeepslateTexture(DynamicTextureSpec value) {
		return new DynamicWorldgenSpec(slot, ores, patches, growth, structures, spawns, value, minExperience, maxExperience);
	}

	public DynamicWorldgenSpec withExperience(int min, int max) {
		return new DynamicWorldgenSpec(slot, ores, patches, growth, structures, spawns, deepslateTexture, min, max);
	}

	public DynamicWorldgenSpec withSlot(int value) {
		return new DynamicWorldgenSpec(value, ores, patches, growth, structures, spawns, deepslateTexture, minExperience,
				maxExperience);
	}

	public boolean isEmpty() {
		return ores.isEmpty() && patches.isEmpty() && growth == null && structures.isEmpty() && spawns.isEmpty();
	}

	public DynamicStructureTemplate structure(String id) {
		for (DynamicStructureTemplate structure : structures) if (structure.id().equals(id)) return structure;
		return null;
	}

	/** The natural-form pool a block definition uses, or null when it must be placed as an ordinary generated block. */
	public static @Nullable NaturalPool poolFor(@Nullable DynamicBlockProperties block, boolean workstationOrStorage) {
		if (block == null || block.assembly() != null || workstationOrStorage) return null;
		if (block.shape() == DynamicBlockShape.FULL_CUBE) return NaturalPool.CUBE;
		if (block.shape() == DynamicBlockShape.CROSS) return NaturalPool.PLANT;
		return null;
	}

	/** Whether a definition with this spec owns a natural-form carrier slot. */
	public boolean needsSlot(DynamicContentType type, @Nullable DynamicBlockProperties block, boolean workstationOrStorage) {
		return type == DynamicContentType.BLOCK && poolFor(block, workstationOrStorage) != null
				&& (!ores.isEmpty() || !patches.isEmpty() || growth != null);
	}

	/** Rules that depend on the owning content's kind and shape. */
	public void validateFor(DynamicContentType type, @Nullable DynamicBlockProperties block,
			@Nullable DynamicEntityProperties entity, boolean workstationOrStorage) {
		boolean isBlock = type == DynamicContentType.BLOCK;
		NaturalPool pool = poolFor(block, workstationOrStorage);
		if (!isBlock && (!ores.isEmpty() || !patches.isEmpty() || growth != null || deepslateTexture != null
				|| maxExperience > 0)) {
			ValidationProblems.report("Ores, patches, growth, deepslate textures, and experience belong to blocks only");
		}
		if (isBlock && !ores.isEmpty() && pool != NaturalPool.CUBE) {
			ValidationProblems.report("Ore veins need a plain full_cube block (no assembly, workstation, or storage)");
		}
		if (isBlock && growth != null && pool != NaturalPool.PLANT) {
			ValidationProblems.report("A growing plant needs shape cross (no assembly, workstation, or storage)");
		}
		if (isBlock && deepslateTexture != null && pool != NaturalPool.CUBE) {
			ValidationProblems.report("deepslateTexture applies to full_cube ores only");
		}
		for (DynamicPlantPatch patch : patches) {
			if (patch.placement() == DynamicNaturalPlacement.CAVE_CEILING && pool != NaturalPool.CUBE) {
				ValidationProblems.report("CAVE_CEILING patches need a full_cube block");
			}
			if (isBlock && pool == null && patch.blocksPerChunk() > MAX_PLACED_BLOCKS_PER_CHUNK) {
				ValidationProblems.report("Blocks that are not full_cube or cross are placed as block entities, so their "
						+ "patches may add at most " + (int) MAX_PLACED_BLOCKS_PER_CHUNK + " blocks per chunk "
						+ "(patchesPerChunk x tries is " + patch.blocksPerChunk() + "); use shape full_cube or cross for "
						+ "denser patches");
			}
			if (patch.blocksPerChunk() > MAX_NATURAL_PATCH_BLOCKS_PER_CHUNK) {
				ValidationProblems.report("A patch rule may add at most " + (int) MAX_NATURAL_PATCH_BLOCKS_PER_CHUNK
						+ " blocks per chunk (patchesPerChunk x tries)");
			}
		}
		if (!spawns.isEmpty()) {
			if (type != DynamicContentType.ENTITY || entity == null) {
				ValidationProblems.report("Spawn rules belong to entities only");
			} else if (entity.movement() == DynamicEntityMovement.VEHICLE) {
				ValidationProblems.report("Vehicles do not spawn naturally");
			}
		}
		for (DynamicStructureTemplate structure : structures) {
			boolean selfBlock = structure.palette().containsValue("self")
					|| "self".equals(structure.foundation());
			if (selfBlock && !isBlock) ValidationProblems.report("Structure '" + structure.id() + "' uses self as a block, "
					+ "but this content is not a block (use it in loot instead)");
		}
		if (growth != null && growth.matureStructure() != null) {
			DynamicStructureTemplate grown = structure(growth.matureStructure());
			if (grown != null && grown.placement() != DynamicStructurePlacement.SURFACE) {
				ValidationProblems.report("A plant grows into a SURFACE structure only");
			}
		}
	}

	private static <T> List<T> append(List<T> base, T[] more) {
		List<T> result = new ArrayList<>(base);
		result.addAll(List.of(more));
		return result;
	}
}
