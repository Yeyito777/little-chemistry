package com.yeyito.littlechemistry.gameplay.uimixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a client screen lay out a vanilla menu's slots (client-side positions only). */
@Mixin(Slot.class)
public interface SlotPositionAccessor {
	@Mutable
	@Accessor("x")
	void littleChemistry$setX(int x);

	@Mutable
	@Accessor("y")
	void littleChemistry$setY(int y);
}
