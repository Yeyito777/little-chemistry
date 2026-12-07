package com.yeyito.littlechemistry.runtime;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The runtime's own constants. {@code little_chemistry} is the engine's registry namespace (carriers, data components,
 * payloads, realm dimensions), whichever mods host the runtime, the way {@code fabric:} belongs to Fabric API.
 */
public final class Engine {
	public static final String NAMESPACE = "little_chemistry";
	/** The Fabric mod id the runtime's classes are loaded as. */
	public static final String MOD_ID = "little_chemistry_runtime";
	public static final Logger LOGGER = LoggerFactory.getLogger(NAMESPACE);

	private Engine() {
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(NAMESPACE, path);
	}
}
