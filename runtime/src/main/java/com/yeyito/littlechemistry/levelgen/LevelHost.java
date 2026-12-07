package com.yeyito.littlechemistry.levelgen;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;

/**
 * The few engine facts level generation needs: the engine namespace (its chunk generator, biome source and carriers are
 * engine registry entries, shared by every host) and where its world files go.
 */
public final class LevelHost {
	private static volatile @org.jspecify.annotations.Nullable MinecraftServer server;

	private LevelHost() {
	}

	/** The running server of this process, or null (clients, tests). */
	public static @org.jspecify.annotations.Nullable MinecraftServer server() {
		return server;
	}

	static void server(@org.jspecify.annotations.Nullable MinecraftServer running) {
		server = running;
	}

	public static Identifier id(String path) {
		return com.yeyito.littlechemistry.runtime.Engine.id(path);
	}

	/** {@code <world>/little-chemistry/<child>} (level maps). */
	public static Path worldPath(MinecraftServer server, String child) {
		return com.yeyito.littlechemistry.runtime.RuntimeStorage.worldFile(server, child).toAbsolutePath().normalize();
	}
}
