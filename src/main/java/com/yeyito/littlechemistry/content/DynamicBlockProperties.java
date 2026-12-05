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
		boolean climbable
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

	/** Resistance to explosions like vanilla's (stone 6, wood 3, glass 0.3, obsidian 1200). */
	public DynamicBlockProperties withBlastResistance(float value) {
		return new DynamicBlockProperties(material, hardness, preferredTool, requiresCorrectTool, shape, directional,
				rarity, redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				value, climbable);
	}

	/** Entities inside the block climb it like a ladder, vine, or scaffolding. */
	public DynamicBlockProperties withClimbable(boolean value) {
		return new DynamicBlockProperties(material, hardness, preferredTool, requiresCorrectTool, shape, directional,
				rarity, redstonePower, comparatorPower, lightLevel, visuallyEmissive, particles, drops, assembly,
				blastResistance, value);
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
		if (assembly != null && (shape != DynamicBlockShape.CUSTOM || !directional)) {
			ValidationProblems.report("Block assemblies require shape=CUSTOM and directional=true");
		}
	}
}
