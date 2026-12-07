package com.yeyito.littlechemistry.worldgen;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a natural full-cube block replaced, kept in its state: it picks the deepslate artwork and is what the block turns
 * back into when its definition is deleted.
 */
public enum NaturalBase implements StringRepresentable {
	STONE("stone"),
	DEEPSLATE("deepslate"),
	TUFF("tuff"),
	NETHERRACK("netherrack"),
	BLACKSTONE("blackstone"),
	BASALT("basalt"),
	END_STONE("end_stone"),
	DIRT("dirt"),
	SAND("sand"),
	GRAVEL("gravel"),
	AIR("air");

	private final String serializedName;

	NaturalBase(String serializedName) {
		this.serializedName = serializedName;
	}

	@Override
	public String getSerializedName() {
		return serializedName;
	}

	public boolean deep() {
		return this == DEEPSLATE || this == TUFF;
	}

	public BlockState revert() {
		return switch (this) {
			case STONE -> Blocks.STONE.defaultBlockState();
			case DEEPSLATE -> Blocks.DEEPSLATE.defaultBlockState();
			case TUFF -> Blocks.TUFF.defaultBlockState();
			case NETHERRACK -> Blocks.NETHERRACK.defaultBlockState();
			case BLACKSTONE -> Blocks.BLACKSTONE.defaultBlockState();
			case BASALT -> Blocks.BASALT.defaultBlockState();
			case END_STONE -> Blocks.END_STONE.defaultBlockState();
			case DIRT -> Blocks.DIRT.defaultBlockState();
			case SAND -> Blocks.SAND.defaultBlockState();
			case GRAVEL -> Blocks.GRAVEL.defaultBlockState();
			case AIR -> Blocks.AIR.defaultBlockState();
		};
	}

	/** The base recorded when a natural block replaces {@code replaced}. */
	public static NaturalBase of(BlockState replaced) {
		Block block = replaced.getBlock();
		if (replaced.isAir() || !replaced.getFluidState().isEmpty()) return AIR;
		if (block == Blocks.DEEPSLATE || block == Blocks.COBBLED_DEEPSLATE) return DEEPSLATE;
		if (block == Blocks.TUFF) return TUFF;
		if (block == Blocks.NETHERRACK) return NETHERRACK;
		if (block == Blocks.BLACKSTONE) return BLACKSTONE;
		if (block == Blocks.BASALT || block == Blocks.SMOOTH_BASALT) return BASALT;
		if (block == Blocks.END_STONE) return END_STONE;
		if (block == Blocks.DIRT || block == Blocks.GRASS_BLOCK || block == Blocks.COARSE_DIRT || block == Blocks.PODZOL
				|| block == Blocks.MYCELIUM || block == Blocks.ROOTED_DIRT || block == Blocks.MUD) return DIRT;
		if (block == Blocks.SAND || block == Blocks.RED_SAND || block == Blocks.SANDSTONE) return SAND;
		if (block == Blocks.GRAVEL) return GRAVEL;
		return STONE;
	}
}
