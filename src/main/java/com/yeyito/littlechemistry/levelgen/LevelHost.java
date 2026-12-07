package com.yeyito.littlechemistry.levelgen;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/** The few host facts level generation needs: the content namespace and where its world files go. */
public final class LevelHost {
	private static volatile String namespace = "little_chemistry";
	private static volatile String worldFolder = "little-chemistry";
	private static volatile @org.jspecify.annotations.Nullable MinecraftServer server;

	private LevelHost() {
	}

	/** Lets a host other than Little Chemistry name its own namespace and per-world folder. */
	public static void configure(String contentNamespace, String folder) {
		namespace = contentNamespace;
		worldFolder = folder;
	}

	/** The running server of this process, or null (clients, tests). */
	public static @org.jspecify.annotations.Nullable MinecraftServer server() {
		return server;
	}

	static void server(@org.jspecify.annotations.Nullable MinecraftServer running) {
		server = running;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(namespace, path);
	}

	/** {@code <world>/<host folder>/<child>} (level maps). */
	public static Path worldPath(MinecraftServer server, String child) {
		return server.getWorldPath(LevelResource.ROOT).resolve(worldFolder).resolve(child).toAbsolutePath().normalize();
	}
}
