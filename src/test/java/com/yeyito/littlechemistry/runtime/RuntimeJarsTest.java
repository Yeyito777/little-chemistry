package com.yeyito.littlechemistry.runtime;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The runtime nested in a host jar has an origin without paths: it must resolve to the jar around it, not throw. */
class RuntimeJarsTest {
	@TempDir Path directory;

	private static ModOrigin pathOrigin(Path jar) {
		return (ModOrigin) Proxy.newProxyInstance(ModOrigin.class.getClassLoader(), new Class<?>[]{ModOrigin.class},
				(proxy, method, args) -> switch (method.getName()) {
					case "getKind" -> ModOrigin.Kind.PATH;
					case "getPaths" -> List.of(jar);
					default -> throw new UnsupportedOperationException(method.getName());
				});
	}

	private static ModOrigin nestedOrigin(String parent) {
		return (ModOrigin) Proxy.newProxyInstance(ModOrigin.class.getClassLoader(), new Class<?>[]{ModOrigin.class},
				(proxy, method, args) -> switch (method.getName()) {
					case "getKind" -> ModOrigin.Kind.NESTED;
					case "getParentModId" -> parent;
					// What Fabric does: a nested mod has no paths of its own.
					case "getPaths" -> throw new UnsupportedOperationException("kind NESTED doesn't have paths");
					default -> throw new UnsupportedOperationException(method.getName());
				});
	}

	private static ModContainer container(ModOrigin origin) {
		return (ModContainer) Proxy.newProxyInstance(ModContainer.class.getClassLoader(),
				new Class<?>[]{ModContainer.class}, (proxy, method, args) -> {
					if (method.getName().equals("getOrigin")) return origin;
					throw new UnsupportedOperationException(method.getName());
				});
	}

	private static FabricLoader loader(Map<String, ModContainer> mods) {
		return (FabricLoader) Proxy.newProxyInstance(FabricLoader.class.getClassLoader(),
				new Class<?>[]{FabricLoader.class}, (proxy, method, args) -> {
					if (method.getName().equals("getModContainer")) return Optional.ofNullable(mods.get((String) args[0]));
					throw new UnsupportedOperationException(method.getName());
				});
	}

	@Test
	void nestedRuntimeResolvesToItsHostJar() throws Exception {
		Path hostJar = Files.writeString(directory.resolve("host.jar"), "jar");
		FabricLoader loader = loader(Map.of(
				"host", container(pathOrigin(hostJar)),
				"little_chemistry_runtime", container(nestedOrigin("host"))));
		assertEquals(List.of(hostJar), RuntimeJars.originPaths(loader, "little_chemistry_runtime"));
		assertEquals(List.of(hostJar), RuntimeJars.originPaths(loader, "host"));
	}

	@Test
	void unknownModsHaveNoOrigin() {
		FabricLoader loader = loader(Map.of("orphan", container(nestedOrigin("gone"))));
		assertEquals(List.of(), RuntimeJars.originPaths(loader, "orphan"));
		assertEquals(List.of(), RuntimeJars.originPaths(loader, "missing"));
	}
}
