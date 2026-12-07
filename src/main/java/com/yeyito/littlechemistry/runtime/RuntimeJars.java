package com.yeyito.littlechemistry.runtime;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The files the runtime and its hosts were loaded from, safe for jar-in-jar: a nested mod's origin has no paths of its
 * own ({@code getPaths()} throws for kind NESTED), so it resolves to the outer jar that contains it (whose size and time
 * change with the nested one), and the runtime's own classes also report their real code source.
 */
public final class RuntimeJars {
	/** Mods whose code generated behavior compiles against beside the runtime: the runtime itself and every host. */
	private static final Set<String> OWNER_MODS = new CopyOnWriteArraySet<>();

	private RuntimeJars() {
	}

	/** A host's mod: its jar joins the compiled-behavior cache key. */
	public static void addOwnerMod(String modId) {
		OWNER_MODS.add(modId);
	}

	/** The files the runtime and its hosts came from (the runtime's own code source first). */
	public static Set<Path> ownerOrigins(FabricLoader loader) {
		Set<Path> files = new LinkedHashSet<>();
		Path own = codeSource(Engine.class);
		if (own != null) files.add(own.toAbsolutePath().normalize());
		List<String> mods = new ArrayList<>(OWNER_MODS);
		mods.add(Engine.MOD_ID);
		java.util.Collections.sort(mods);
		for (String mod : mods) {
			for (Path path : originPaths(loader, mod)) files.add(path.toAbsolutePath().normalize());
		}
		return files;
	}

	/**
	 * Whether every owner was loaded from a jar file. A development run loads from class directories whose size and
	 * time do not change with every rebuild, so caches keyed on them would go stale.
	 */
	public static boolean fromJars(FabricLoader loader) {
		Set<Path> files = ownerOrigins(loader);
		return !files.isEmpty() && files.stream().allMatch(Files::isRegularFile);
	}

	/** A mod's origin files, following nested mods out to the jar that contains them; empty when unknown. */
	public static List<Path> originPaths(FabricLoader loader, String modId) {
		Optional<ModContainer> container = loader.getModContainer(modId);
		for (int depth = 0; container.isPresent() && depth < 8; depth++) {
			ModOrigin origin = container.get().getOrigin();
			try {
				if (origin.getKind() == ModOrigin.Kind.PATH) return List.copyOf(origin.getPaths());
				if (origin.getKind() != ModOrigin.Kind.NESTED) return List.of();
				container = loader.getModContainer(origin.getParentModId());
			} catch (UnsupportedOperationException unavailable) {
				return List.of();
			}
		}
		return List.of();
	}

	/** The jar file or class directory a class was loaded from, or null. */
	public static Path codeSource(Class<?> type) {
		try {
			var source = type.getProtectionDomain().getCodeSource();
			return source == null || source.getLocation() == null ? null : Path.of(source.getLocation().toURI());
		} catch (Exception unknown) {
			return null;
		}
	}
}
