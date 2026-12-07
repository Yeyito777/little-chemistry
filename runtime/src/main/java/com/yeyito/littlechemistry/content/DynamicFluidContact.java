package com.yeyito.littlechemistry.content;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * What a generated fluid block turns into when it touches another fluid, like lava meeting water. {@code touching} is
 * {@code water}, {@code lava}, or the content name of another generated fluid (its bucket's id). The touching block
 * becomes {@code sourceBecomes} if it is a source and {@code flowingBecomes} if it is flowing; each is a registered block
 * id such as {@code minecraft:obsidian}, or null to leave that kind unchanged.
 */
public record DynamicFluidContact(String touching, @Nullable String sourceBecomes, @Nullable String flowingBecomes) {
	public DynamicFluidContact {
		if (touching == null || !touching.strip().toLowerCase(java.util.Locale.ROOT).matches("[a-z0-9_]{1,64}")) {
			throw new IllegalArgumentException("Fluid contact 'touching' must be water, lava, or a generated fluid's content name");
		}
		touching = touching.strip().toLowerCase(java.util.Locale.ROOT);
		sourceBecomes = normalizeBlock(sourceBecomes);
		flowingBecomes = normalizeBlock(flowingBecomes);
		if (sourceBecomes == null && flowingBecomes == null) {
			throw new IllegalArgumentException("A fluid contact must turn the source, the flowing fluid, or both into a block");
		}
	}

	private static String normalizeBlock(String value) {
		if (value == null || value.isBlank()) return null;
		String normalized = value.strip().toLowerCase(java.util.Locale.ROOT);
		Identifier id = Identifier.tryParse(normalized.contains(":") ? normalized : "minecraft:" + normalized);
		if (id == null) throw new IllegalArgumentException("Fluid contact block id is invalid: " + value);
		return id.toString();
	}

	/** The block for a source or flowing fluid block, or null; unknown ids resolve to null rather than air. */
	public @Nullable Block result(boolean source) {
		String id = source ? sourceBecomes : flowingBecomes;
		if (id == null) return null;
		Identifier parsed = Identifier.tryParse(id);
		return parsed == null ? null : BuiltInRegistries.BLOCK.getOptional(parsed).orElse(null);
	}

	/** Verification: every named block must exist in this game. */
	public void requireRegisteredBlocks() {
		for (String id : new String[] {sourceBecomes, flowingBecomes}) {
			if (id == null) continue;
			if (!BuiltInRegistries.BLOCK.containsKey(Identifier.parse(id))) {
				throw new IllegalArgumentException("Fluid contact names an unknown block: " + id);
			}
		}
	}
}
