package com.yeyito.littlechemistry.content;

import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;

/**
 * The registries generated item components resolve against. Data-driven entries (enchantments, damage types, block
 * transformers) are distinct objects on the server and on a connected client, even in single player, so a stack built on
 * the client render thread uses the client's registries and everything else uses the server's.
 */
public final class DynamicRegistryAccess {
	private static volatile HolderLookup.Provider server;
	private static volatile Thread serverThread;
	private static volatile HolderLookup.Provider client;

	private DynamicRegistryAccess() {
	}

	public static void serverStarted(MinecraftServer started) {
		server = started.registryAccess();
		serverThread = started.getRunningThread();
	}

	public static void serverStopped() {
		server = null;
		serverThread = null;
	}

	public static void clientJoined(HolderLookup.Provider registries) {
		client = registries;
	}

	public static void clientLeft() {
		client = null;
	}

	/** Test and tool hook: one provider for every thread. */
	public static void setForTesting(HolderLookup.Provider registries) {
		server = registries;
		serverThread = null;
		client = null;
	}

	/** The registries for stacks built on this thread, or null before any world is loaded. */
	public static HolderLookup.Provider current() {
		HolderLookup.Provider clientRegistries = client;
		HolderLookup.Provider serverRegistries = server;
		if (clientRegistries != null && (serverRegistries == null || Thread.currentThread() != serverThread)) {
			return clientRegistries;
		}
		return serverRegistries;
	}

	/** The server's registries when one is running (generation and verification work), else {@link #current()}. */
	public static HolderLookup.Provider serverOrCurrent() {
		HolderLookup.Provider serverRegistries = server;
		return serverRegistries != null ? serverRegistries : current();
	}
}
