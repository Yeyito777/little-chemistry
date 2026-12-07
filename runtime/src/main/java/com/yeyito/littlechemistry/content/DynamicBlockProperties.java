package com.yeyito.littlechemistry.content;

import net.minecraft.world.item.Rarity;

import java.util.List;

public record DynamicBlockProperties(
			DynamicMaterial material,
			float hardness,
			DynamicTool preferredTool,
			boolean requiresCorrectTool,
			DynamicBlockShape shape,
			boolean directional,
			Rarity rarity,
			int redstonePower,
			int comparatorPower,
			int lightLevel,
		boolean visuallyEmissive,
		List<DynamicParticleEmitter> particles,
		DynamicBlockDrops drops,
		DynamicBlockAssembly assembly,
		float blastResistance,
		boolean climbable,
		DynamicBlockRules rules
) {
	public static final DynamicBlockProperties DEFAULT = new DynamicBlockProperties(
			DynamicMaterial.STONE, 1.5F, DynamicTool.NONE, false, DynamicBlockShape.FULL_CUBE,
			false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT
	);
	// Package-private: the API digest reads public constants reflectively, which would initialize DEFAULT (and the
	// game's sound registry through DynamicMaterial) wherever the game is not bootstrapped.
	/** Explosion resistance of blocks that do not choose one (stone's). */
	static final float DEFAULT_BLAST_RESISTANCE = 6.0F;
	/** Obsidian's: the strongest a breakable vanilla block gets. */
	static final float MAX_BLAST_RESISTANCE = 1200.0F;
	static final float UNSET_BLAST_RESISTANCE = -1.0F;
	/** Ambient emitters roll once per client animation tick each, so a few cost nothing measurable. */
	static final int MAX_PARTICLE_EMITTERS = 4;

	/** Compatibility constructor for blocks created before blast resistance and climbing. */
	public DynamicBlockProperties(DynamicMaterial material, float hardness, DynamicTool preferredTool,
			boolean requiresCorrectTool, DynamicBlockShape shape, boolean directional, Rarity rarity,
			int redstonePower, int comparatorPower, int lightLevel, boolean visuallyEmissive,
			List<DynamicParticleEmitter> particles, DynamicBlockDrops drops, DynamicBlockAssembly assembly) {
		this(material, hardness, preferredTool, requiresCorrectTool, shape, directional, rarity,
				redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				UNSET_BLAST_RESISTANCE, false);
	}

	/** Compatibility constructor for blocks created before fire, placement, and mining-tier rules. */
	public DynamicBlockProperties(DynamicMaterial material, float hardness, DynamicTool preferredTool,
			boolean requiresCorrectTool, DynamicBlockShape shape, boolean directional, Rarity rarity,
			int redstonePower, int comparatorPower, int lightLevel, boolean visuallyEmissive,
			List<DynamicParticleEmitter> particles, DynamicBlockDrops drops, DynamicBlockAssembly assembly,
			float blastResistance, boolean climbable) {
		this(material, hardness, preferredTool, requiresCorrectTool, shape, directional, rarity,
				redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				blastResistance, climbable, DynamicBlockRules.DEFAULT);
	}

	/** Resistance to explosions like vanilla's (stone 6, wood 3, glass 0.3, obsidian 1200). */
	public DynamicBlockProperties withBlastResistance(float value) {
		return new DynamicBlockProperties(material, hardness, preferredTool, requiresCorrectTool, shape, directional,
				rarity, redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				value, climbable, rules);
	}

	/** Entities inside the block climb it like a ladder, vine, or scaffolding. */
	public DynamicBlockProperties withClimbable(boolean value) {
		return new DynamicBlockProperties(material, hardness, preferredTool, requiresCorrectTool, shape, directional,
				rarity, redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				blastResistance, value, rules);
	}

	private DynamicBlockProperties withRules(DynamicBlockRules value) {
		return new DynamicBlockProperties(material, hardness, preferredTool, requiresCorrectTool, shape, directional,
				rarity, redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				blastResistance, climbable, value);
	}

	/**
	 * Burns like vanilla wood or wool: {@code igniteOdds} is how readily nearby fire catches on it, {@code burnOdds} how
	 * fast fire destroys it (vanilla planks 5/20, wool 30/60, hay 60/20; 0/0 = fireproof, the default). Lava beside it
	 * sets it alight. A storage block or workstation that burns drops what it holds.
	 */
	public DynamicBlockProperties withFlammability(int igniteOdds, int burnOdds) {
		return withFlammability(igniteOdds, burnOdds, igniteOdds > 0);
	}

	/** {@link #withFlammability(int, int)} choosing separately whether lava beside it sets it alight. */
	public DynamicBlockProperties withFlammability(int igniteOdds, int burnOdds, boolean lavaIgnites) {
		return withRules(rules.withFlammability(igniteOdds, burnOdds, lavaIgnites));
	}

	/** Attach faces, placement rotation, needed support, and replaceability; see {@link DynamicBlockPlacement}. */
	public DynamicBlockProperties withPlacement(DynamicBlockPlacement value) {
		return withRules(rules.withPlacement(value));
	}

	/**
	 * The weakest tool tier of {@code preferredTool} that mines it for drops (e.g. IRON: iron, diamond, netherite
	 * pickaxes). Needs {@code requiresCorrectTool}; weaker tools mine it slowly and get nothing, like diamond ore.
	 */
	public DynamicBlockProperties withMiningTier(DynamicBreakingPower value) {
		return withRules(rules.withMiningTier(value));
	}

	/**
	 * Placed as a plain block: no block entity, a block state of a pooled plain carrier, with optional named states
	 * (on/off/broken...); see {@link DynamicPlainBlock} and {@code reference/contracts/plain-blocks.md}.
	 */
	public DynamicBlockProperties withPlain(DynamicPlainBlock value) {
		return withRules(rules.withPlain(value));
	}

	/** The plain-block form, or null for a block-entity block. */
	public DynamicPlainBlock plain() { return rules == null ? null : rules.plain(); }

	public int igniteOdds() { return rules.igniteOdds(); }

	public int burnOdds() { return rules.burnOdds(); }

	public boolean flammable() { return rules.flammable(); }

	public boolean lavaIgnites() { return rules.lavaIgnites(); }

	public DynamicBlockPlacement placement() { return rules.placement(); }

	public DynamicBreakingPower miningTier() { return rules.miningTier(); }

	/** How placement turns the model: the placement rule's, else facing the player for directional blocks and assemblies. */
	public DynamicBlockRotation rotation() {
		DynamicBlockPlacement placement = rules.placement();
		if (placement != null && placement.rotation() != DynamicBlockRotation.NONE) return placement.rotation();
		return directional || assembly != null ? DynamicBlockRotation.FACING : DynamicBlockRotation.NONE;
	}

	/** Whether placement takes the horizontal facing from the player (otherwise north, or out of a wall). */
	public boolean facesPlayer() {
		DynamicBlockPlacement placement = rules.placement();
		return directional || placement != null && (placement.rotation() == DynamicBlockRotation.FACING
				|| placement.rotation() == DynamicBlockRotation.ATTACHED);
	}

	public boolean hasBlastResistance() {
		return blastResistance >= 0.0F;
	}

	/** The resistance explosions see: the chosen one, or stone's. */
	public float effectiveBlastResistance() {
		return hasBlastResistance() ? blastResistance : DEFAULT_BLAST_RESISTANCE;
	}

	/** Compatibility constructor for blocks created before multiblock assemblies. */
	public DynamicBlockProperties(DynamicMaterial material, float hardness, DynamicTool preferredTool,
			boolean requiresCorrectTool, DynamicBlockShape shape, boolean directional, Rarity rarity,
			int redstonePower, int comparatorPower, int lightLevel, boolean visuallyEmissive,
			List<DynamicParticleEmitter> particles, DynamicBlockDrops drops) {
		this(material, hardness, preferredTool, requiresCorrectTool, shape, directional, rarity,
				redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, (DynamicBlockAssembly) null);
	}

	/** Compatibility constructor for catalogs and callers predating directional blocks and block rarity. */
	public DynamicBlockProperties(DynamicMaterial material, float hardness, DynamicTool preferredTool,
			boolean requiresCorrectTool, DynamicBlockShape shape, int redstonePower, int comparatorPower,
			int lightLevel, boolean visuallyEmissive, List<DynamicParticleEmitter> particles) {
		this(material, hardness, preferredTool, requiresCorrectTool, shape, false, Rarity.COMMON,
				redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, DynamicBlockDrops.DEFAULT);
	}

	/** Compatibility constructor for callers predating directional blocks and declarative drops. */
	public DynamicBlockProperties(DynamicMaterial material, float hardness, DynamicTool preferredTool,
			boolean requiresCorrectTool, DynamicBlockShape shape, Rarity rarity, int redstonePower,
			int comparatorPower, int lightLevel, boolean visuallyEmissive,
			List<DynamicParticleEmitter> particles) {
		this(material, hardness, preferredTool, requiresCorrectTool, shape, false, rarity,
				redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, DynamicBlockDrops.DEFAULT);
	}

	/** Compatibility constructor for callers predating declarative block drops. */
	public DynamicBlockProperties(DynamicMaterial material, float hardness, DynamicTool preferredTool,
			boolean requiresCorrectTool, DynamicBlockShape shape, boolean directional, Rarity rarity, int redstonePower,
			int comparatorPower, int lightLevel, boolean visuallyEmissive, List<DynamicParticleEmitter> particles) {
		this(material, hardness, preferredTool, requiresCorrectTool, shape, directional, rarity,
				redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, DynamicBlockDrops.DEFAULT);
	}

	public DynamicBlockProperties {
		if (material == null || preferredTool == null || shape == null || rarity == null || drops == null) {
			throw new IllegalArgumentException("Block material, preferred tool, shape, rarity, and drops are required");
		}
		if (!Float.isFinite(hardness) || hardness < 0.0F || hardness > 50.0F) {
			throw new IllegalArgumentException("Block hardness must be between 0 and 50");
		}
		if (redstonePower < 0 || redstonePower > 15 || comparatorPower < 0 || comparatorPower > 15) {
			throw new IllegalArgumentException("Block redstone and comparator power must be between 0 and 15");
		}
		if (lightLevel < 0 || lightLevel > 15) throw new IllegalArgumentException("Block light level must be between 0 and 15");
		particles = List.copyOf(particles);
		if (particles.size() > MAX_PARTICLE_EMITTERS) {
			ValidationProblems.report("A block may have at most " + MAX_PARTICLE_EMITTERS + " particle emitters");
		}
		if (blastResistance != UNSET_BLAST_RESISTANCE && (!Float.isFinite(blastResistance) || blastResistance < 0.0F
				|| blastResistance > MAX_BLAST_RESISTANCE)) {
			ValidationProblems.report("Block blast resistance must be between 0 and " + (int) MAX_BLAST_RESISTANCE
					+ " (obsidian)");
		}
		if (rules == null) rules = DynamicBlockRules.DEFAULT;
		if (assembly != null && shape != DynamicBlockShape.CUSTOM) {
			ValidationProblems.report("Block assemblies require shape=CUSTOM");
		}
		DynamicBlockPlacement placement = rules.placement();
		if (placement != null && placement.rotation().tilts()
				&& (assembly != null || shape == DynamicBlockShape.FENCE)) {
			ValidationProblems.report("Assemblies and fences turn only about the vertical: use placement rotation "
					+ "none or facing, not " + placement.rotation().serializedName());
		}
		if (rules.miningTier() != DynamicBreakingPower.NONE
				&& (preferredTool == DynamicTool.NONE || !requiresCorrectTool)) {
			ValidationProblems.report("A block miningTier needs a preferredTool and requiresCorrectTool=true");
		}
	}
}
