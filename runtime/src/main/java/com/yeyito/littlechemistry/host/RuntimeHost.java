package com.yeyito.littlechemistry.host;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;
import java.util.Set;

/** A registered host: its spec plus what the runtime derives from it. */
public final class RuntimeHost {
	private final HostSpec spec;
	private final Set<String> results;
	private final Set<String> contracts;

	RuntimeHost(HostSpec spec) {
		this.spec = spec;
		java.util.Set<String> results = new java.util.HashSet<>();
		java.util.Set<String> contracts = new java.util.HashSet<>(Set.of("rejection.md"));
		for (Capability capability : spec.capabilities()) {
			results.addAll(capability.results());
			contracts.addAll(capability.contracts());
		}
		this.results = Set.copyOf(results);
		this.contracts = Set.copyOf(contracts);
	}

	public HostSpec spec() {
		return spec;
	}

	public String namespace() {
		return spec.namespace();
	}

	public String displayName() {
		return spec.displayName();
	}

	public GenerationProfile generation() {
		return spec.generation();
	}

	public String exocortexApp() {
		return spec.exocortexApp();
	}

	public boolean allows(Capability capability) {
		return spec.capabilities().contains(capability);
	}

	/** Whether every capability is allowed: the job reference is then exactly the engine's. */
	public boolean allowsEverything() {
		return spec.capabilities().containsAll(Capability.all());
	}

	/** Whether a {@code kind:capability} result selection (e.g. {@code block:storage}, or {@code existing}) is allowed. */
	public boolean allowsResult(String selection) {
		return results.contains(selection);
	}

	/** Whether an engine contract file ({@code item.md}) is offered to this host's jobs. */
	public boolean allowsContract(String file) {
		return contracts.contains(file);
	}

	/** {@code <world>/<dataFolder>}: this host's own files. Created on demand. */
	public Path dataRoot(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(spec.dataFolder()).toAbsolutePath().normalize();
	}

	/** The engine's per-world folder, shared by every host. */
	public Path engineRoot(MinecraftServer server) {
		return RuntimeStorage.worldRoot(server);
	}

	/** {@code "[Name] "} in aqua, for the start of a player message. */
	public MutableComponent prefix() {
		return Component.literal(spec.chatPrefix() + " ").withStyle(ChatFormatting.AQUA);
	}

	/** {@code "[Name] message"}, all in one style. */
	public MutableComponent message(String message, ChatFormatting style) {
		return Component.literal(spec.chatPrefix() + " " + message).withStyle(style);
	}

	@Override
	public String toString() {
		return "host " + spec.namespace();
	}
}
