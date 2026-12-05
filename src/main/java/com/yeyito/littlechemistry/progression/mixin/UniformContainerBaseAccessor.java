package com.yeyito.littlechemistry.progression.mixin;

import net.minecraft.world.level.storage.loot.entries.UniformContainerBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A loot entry's weight, for invented loot that replaces single-pick rolls by weight. */
@Mixin(UniformContainerBase.class)
public interface UniformContainerBaseAccessor {
	@Accessor("weight")
	int littlechemistry$weight();
}
