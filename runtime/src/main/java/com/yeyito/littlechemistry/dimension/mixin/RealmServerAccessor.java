package com.yeyito.littlechemistry.dimension.mixin;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.concurrent.Executor;

/** What creating a level at runtime needs from the server: its level map, worker executor, and world storage. */
@Mixin(MinecraftServer.class)
public interface RealmServerAccessor {
	@Accessor("levels")
	Map<ResourceKey<Level>, ServerLevel> littlechemistry$levels();

	@Accessor("executor")
	Executor littlechemistry$executor();

	@Accessor("storageSource")
	LevelStorageSource.LevelStorageAccess littlechemistry$storageSource();
}
