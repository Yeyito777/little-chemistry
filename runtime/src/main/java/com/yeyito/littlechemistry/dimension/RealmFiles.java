package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/** The realm engine's namespace, logger, and world files (one place, so a runtime host can move them). */
public final class RealmFiles {
	/** Engine namespace of realm ids, carriers, and levels. */
	public static final String NAMESPACE = "little_chemistry";
	public static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/realms");

	private RealmFiles() {
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(NAMESPACE, path);
	}

	/** A realm engine file in the world folder ({@code <world>/little-chemistry/<name>}). */
	public static Path file(MinecraftServer server, String name) {
		return RuntimeStorage.worldRoot(server).resolve(name);
	}
}
