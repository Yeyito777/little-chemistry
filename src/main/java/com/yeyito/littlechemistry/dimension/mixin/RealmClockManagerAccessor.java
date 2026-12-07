package com.yeyito.littlechemistry.dimension.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Runtime realm clocks need an instance in the server's clock map. */
@Mixin(ServerClockManager.class)
public interface RealmClockManagerAccessor {
	@Accessor("clocks")
	Map<Holder<WorldClock>, ServerClockManager.ServerClockInstance> littlechemistry$clocks();
}
