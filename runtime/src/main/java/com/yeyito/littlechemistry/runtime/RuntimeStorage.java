package com.yeyito.littlechemistry.runtime;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/**
 * Where the runtime keeps its files. Engine data is shared by every host of the runtime and stays in the folders Little
 * Chemistry has always used, so existing worlds load unchanged: {@code <world>/little-chemistry/} (catalog, slot pools,
 * realms, jobs, generation workspace), {@code config/little-chemistry/} (engine and client settings, client caches) and
 * {@code .little-chemistry/} in the game directory (compiled-class caches). Host-only files go in each host's own
 * data folder ({@link com.yeyito.littlechemistry.host.RuntimeHost#dataRoot}).
 */
public final class RuntimeStorage {
	/** The engine's folder inside each world. */
	public static final String WORLD_FOLDER = "little-chemistry";
	/** The engine's folder inside the game's {@code config/} directory. */
	public static final String CONFIG_FOLDER = "little-chemistry";
	/** The engine's cache folder in the game directory. */
	public static final String GAME_CACHE_FOLDER = ".little-chemistry";

	private RuntimeStorage() {
	}

	/** {@code <world>/little-chemistry}. */
	public static Path worldRoot(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(WORLD_FOLDER);
	}

	/** {@code <world>/little-chemistry/<name>}. */
	public static Path worldFile(MinecraftServer server, String name) {
		return worldRoot(server).resolve(name);
	}

	/** The engine folder of a world directory that is not open yet. */
	public static Path worldRoot(Path worldDirectory) {
		return worldDirectory.resolve(WORLD_FOLDER);
	}

	/** {@code config/little-chemistry}. */
	public static Path configDir() {
		return FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FOLDER);
	}

	/** {@code <game dir>/.little-chemistry}. */
	public static Path gameCacheDir() {
		return FabricLoader.getInstance().getGameDir().resolve(GAME_CACHE_FOLDER);
	}

	/** {@code ~/.config/little-chemistry}: per-user files outside any game directory (the Exocortex socket hint). */
	public static Path userConfigDir() {
		return Path.of(System.getProperty("user.home"), ".config", CONFIG_FOLDER);
	}
}
