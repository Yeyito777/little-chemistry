package com.yeyito.littlechemistry.fluid;

import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/** Which generated fluid an entity is in, for movement, current, and breathing. */
public final class DynamicFluidMovement {
	private DynamicFluidMovement() {
	}

	/** True when any generated fluid reaches the entity's box (from the tracker vanilla updates every tick). */
	public static boolean inGeneratedFluid(Entity entity) {
		return entity.getFluidHeight(DynamicFluids.TAG) > 0.0;
	}

	/** The spec of the generated fluid around the entity: at its eyes, middle, or feet, in that order. */
	public static @Nullable DynamicFluidSpec dominant(Entity entity) {
		if (!inGeneratedFluid(entity)) return null;
		DynamicFluidSpec spec = at(entity, entity.getEyeY());
		if (spec == null) spec = at(entity, entity.getY() + entity.getBbHeight() * 0.5);
		if (spec == null) spec = at(entity, entity.getY() + 0.05);
		if (spec == null) spec = at(entity, entity.getY() - 0.05);
		return spec;
	}

	/** The generated fluid with its surface above the entity's eyes, or null. */
	public static @Nullable DynamicFluidSpec atEyes(Entity entity) {
		if (!entity.isEyeInFluid(DynamicFluids.TAG)) return null;
		return at(entity, entity.getEyeY());
	}

	private static @Nullable DynamicFluidSpec at(Entity entity, double y) {
		BlockPos position = BlockPos.containing(entity.getX(), y, entity.getZ());
		FluidState state = entity.level().getFluidState(position);
		int slot = DynamicFluids.slotOf(state.getType());
		return slot < 0 ? null : DynamicFluids.spec(slot);
	}
}
