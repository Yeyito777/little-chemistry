package com.yeyito.littlechemistry.levelgen;

import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A block a level writes: resolved once from a reference ({@code minecraft:oak_planks}, {@code
 * minecraft:oak_stairs[facing=east,half=top]}, {@code self}, {@code content:<name>}, {@code content:<name>[state=broken]})
 * by {@link LevelCanvas#block}. Immutable and shared by every thread.
 */
public final class LevelBlock {
	final int id;
	final String reference;
	final BlockState state;
	/** Generated content whose carrier block entity is bound when placed, or null. */
	final @Nullable String carrier;
	final int color;
	final int transformBase;

	LevelBlock(int id, String reference, BlockState state, @Nullable String carrier, int color, int transformBase) {
		this.id = id;
		this.reference = reference;
		this.state = state;
		this.carrier = carrier;
		this.color = color;
		this.transformBase = transformBase;
	}

	/** The reference it was made from. */
	public String reference() {
		return reference;
	}

	public boolean isAir() {
		return state.isAir();
	}

	/** Light the block gives off (0-15). */
	public int light() {
		return state.getLightEmission();
	}

	/** The block state written (stand-ins for this result's own blocks while verifying). */
	public BlockState state() {
		return state;
	}

	@Override
	public String toString() {
		return reference;
	}
}
