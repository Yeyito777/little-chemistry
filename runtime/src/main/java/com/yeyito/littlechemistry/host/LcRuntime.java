package com.yeyito.littlechemistry.host;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.runtime.RuntimeBootstrap;
import com.yeyito.littlechemistry.runtime.RuntimeJars;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.MutableComponent;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The entry point for mods that host the runtime. Call {@link #register} from your {@code onInitialize}; it initializes
 * the runtime first (idempotent, whichever mod's entrypoint runs first). One runtime instance serves every host in the
 * game: definitions carry their host's namespace, and each host's AI jobs get its own prompts, contracts, capabilities
 * and Exocortex app.
 */
public final class LcRuntime {
	private static final Map<String, RuntimeHost> HOSTS = new LinkedHashMap<>();
	/** Answers for a namespace no host registered (unit tests, a removed host's leftovers): everything, engine prompts. */
	private static final Map<String, RuntimeHost> FALLBACKS = new java.util.concurrent.ConcurrentHashMap<>();

	private LcRuntime() {
	}

	/** Registers the runtime's content, payloads and lifecycle hooks once per game. Safe to call any number of times. */
	public static void ensureInitialized() {
		RuntimeBootstrap.initialize();
	}

	/** Registers a host. Call during {@code onInitialize} (registries freeze afterwards). */
	public static RuntimeHost register(HostSpec spec) {
		ensureInitialized();
		return add(spec);
	}

	/** Registers without initializing the runtime (unit tests). */
	static synchronized RuntimeHost add(HostSpec spec) {
		if (HOSTS.containsKey(spec.namespace())) {
			throw new IllegalStateException("A runtime host with namespace " + spec.namespace() + " is already registered");
		}
		for (RuntimeHost other : HOSTS.values()) {
			if (other.exocortexApp().equals(spec.exocortexApp())) {
				throw new IllegalStateException("Hosts " + other.namespace() + " and " + spec.namespace()
						+ " both use Exocortex app " + spec.exocortexApp());
			}
		}
		RuntimeHost host = new RuntimeHost(spec);
		HOSTS.put(spec.namespace(), host);
		RuntimeJars.addOwnerMod(spec.modId());
		Engine.LOGGER.info("Little Chemistry runtime host {} registered ({} capabilities, app {})", spec.namespace(),
				spec.capabilities().size(), spec.exocortexApp());
		return host;
	}

	public static synchronized Collection<RuntimeHost> hosts() {
		return List.copyOf(HOSTS.values());
	}

	public static synchronized Optional<RuntimeHost> host(String namespace) {
		return Optional.ofNullable(HOSTS.get(namespace));
	}

	/**
	 * Whether some registered host offers this capability, so the runtime turns on what serves it in the running game
	 * (an NPC's chat and Talk key, the quest log and its key, their commands). With no host registered it answers true,
	 * like {@link #hostOrFallback}.
	 */
	public static synchronized boolean offers(Capability capability) {
		if (HOSTS.isEmpty()) return true;
		for (RuntimeHost host : HOSTS.values()) if (host.allows(capability)) return true;
		return false;
	}

	/**
	 * Whether content owned by {@code namespace} uses this capability now: its host allows it (a host that is not
	 * installed counts as allowing everything) and some registered host offers it. Content that fails this keeps
	 * loading; the runtime just ignores that part of it (a talking NPC stays a silent creature, quests stay out of
	 * the quest log).
	 */
	public static boolean offers(Capability capability, String namespace) {
		return offers(capability) && hostOrFallback(namespace).allows(capability);
	}

	/** Whether a host registered this namespace. */
	public static synchronized boolean registered(String namespace) {
		return HOSTS.containsKey(namespace);
	}

	/**
	 * The host for a namespace, or a stand-in that allows everything with the engine's neutral prompts when none
	 * registered it (so engine code never has to handle a missing host).
	 */
	public static RuntimeHost hostOrFallback(String namespace) {
		String key = namespace == null ? Engine.NAMESPACE : namespace;
		RuntimeHost registered;
		synchronized (LcRuntime.class) {
			registered = HOSTS.get(key);
		}
		if (registered != null) return registered;
		return FALLBACKS.computeIfAbsent(key, missing -> new RuntimeHost(HostSpec.builder(missing)
				.displayName(missing.equals(Engine.NAMESPACE) ? "Little Chemistry" : missing).build()));
	}

	/**
	 * The host engine-wide messages speak for: the one that owns the engine namespace (Little Chemistry) when present,
	 * else the first registered host, else a stand-in.
	 */
	public static RuntimeHost defaultHost() {
		synchronized (LcRuntime.class) {
			RuntimeHost engine = HOSTS.get(Engine.NAMESPACE);
			if (engine != null) return engine;
			if (!HOSTS.isEmpty()) return HOSTS.values().iterator().next();
		}
		return hostOrFallback(Engine.NAMESPACE);
	}

	/** {@code "[Name] "} of the default host, for engine-wide player messages. */
	public static MutableComponent prefix() {
		return defaultHost().prefix();
	}

	/** {@code "[Name] message"} in one style, from the default host. */
	public static MutableComponent message(String message, ChatFormatting style) {
		return defaultHost().message(message, style);
	}

	/** The plain prefix text ({@code "[Little Chemistry] "}) of the default host. */
	public static String prefixText() {
		return defaultHost().spec().chatPrefix() + " ";
	}

	/** Test hook: forgets every registered host. */
	static synchronized void resetForTests() {
		HOSTS.clear();
		FALLBACKS.clear();
	}
}
