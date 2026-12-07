package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.runtime.Engine;

import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.LiveFeature;
import com.yeyito.littlechemistry.network.LiveMessagePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enables and disables generated {@link LiveFeature}s so that exactly the features of the loaded world are active in
 * this process. The server side (dedicated, LAN host, or single-player) drives activation from its loaded behaviors; a
 * remote multiplayer client drives it from the definitions it receives.
 */
public final class LiveRuntime {
	public enum Side { SERVER, CLIENT }

	/** Client-only half, installed by the client entrypoint so this class never references client classes. */
	public interface ClientBridge {
		Object create(LiveFeatureContext context, boolean validationOnly);

		void disable(Object clientPart);

		/** Shows a red chat line to the local player (once the player exists). */
		default void tellPlayer(String message) {
		}
	}

	private static final Map<String, Active> ACTIVE = new LinkedHashMap<>();
	private static final Set<String> DISABLE_REQUESTS = ConcurrentHashMap.newKeySet();
	/** Player UUID + environment verdict already explained to that player this server run. */
	private static final Set<String> TOLD_PLAYERS = ConcurrentHashMap.newKeySet();
	private static volatile MinecraftServer server;
	private static volatile ClientBridge clientBridge;

	private LiveRuntime() {
	}

	private record Active(Side side, DynamicBehavior behavior, LiveFeatureContext context, boolean failed) {
	}

	public static void initialize() {
		PayloadTypeRegistry.serverboundPlay().registerLarge(LiveMessagePayload.TYPE, LiveMessagePayload.CODEC,
				LiveMessagePayload.MAX_BYTES);
		PayloadTypeRegistry.clientboundPlay().registerLarge(LiveMessagePayload.TYPE, LiveMessagePayload.CODEC,
				LiveMessagePayload.MAX_BYTES);
		PayloadTypeRegistry.serverboundPlay().registerLarge(com.yeyito.littlechemistry.network.LiveFailurePayload.TYPE,
				com.yeyito.littlechemistry.network.LiveFailurePayload.CODEC,
				com.yeyito.littlechemistry.network.LiveFailurePayload.MAX_REPORT * 4 + 1024);
		ServerPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.LiveFailurePayload.TYPE,
				(payload, context) -> {
					FeatureFailures.Sink sink = serverSink;
					String player = context.player().getPlainTextName();
					LiveFailureTriage.Verdict verdict = LiveFailureTriage.classify(payload.report());
					if (payload.report().contains("Where: " + REMOTE_COMPILE)
							|| LiveFailureTriage.isEnvironmentFault(verdict)) {
						// The server verified this source, so a client that cannot compile or hook it has an
						// environment fault; tell that player (once per fault) instead of "repairing" correct code.
						if (TOLD_PLAYERS.add(context.player().getUUID() + "|" + verdict)) {
							LiveLog.LOGGER.warn("{} cannot run {} on their client ({}); not repairing verified code",
									player, payload.name(), verdict);
							if (LiveFailureTriage.isEnvironmentFault(verdict)) {
								context.player().sendSystemMessage(net.minecraft.network.chat.Component.literal(
										com.yeyito.littlechemistry.host.LcRuntime.prefixText() + "Live features cannot run on your game: "
												+ LiveFailureTriage.advice(verdict))
										.withStyle(net.minecraft.ChatFormatting.RED));
							}
						}
						return;
					}
					if (!currentSource(payload.name(), payload.sourceHash())) {
						LiveLog.LOGGER.info("Dropped {}'s failure report for {}: it ran a replaced version",
								player, payload.name());
						return;
					}
					if (sink != null) {
						sink.failed(payload.name(), "Reported by remote client " + context.player().getPlainTextName()
								+ "\n" + payload.report());
					}
				});
		ServerPlayNetworking.registerGlobalReceiver(LiveMessagePayload.TYPE, (payload, context) -> {
			LiveFeatureContext feature = context(payload.feature());
			if (feature != null) feature.receiveFromClient(context.player(), payload.channel(), payload.message());
		});
		ServerLifecycleEvents.SERVER_STARTING.register(started -> {
			server = started;
			LiveHooks.setServerThread(Thread.currentThread());
			LiveHooks.setServerStopping(false);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> LiveHooks.setServerStopping(true));
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			reconcile(Side.SERVER, Map.of());
			if (server == stopped) server = null;
		});
		ServerTickEvents.END_SERVER_TICK.register(LiveRuntime::tick);
		HookManager.warmUp();
	}

	/** True when a client report names the behavior version the server currently publishes (or carries no hash). */
	static boolean currentSource(String name, String sourceHash) {
		if (sourceHash == null || sourceHash.isEmpty()) return true;
		var manager = com.yeyito.littlechemistry.content.DynamicContentManager.active();
		var definition = manager == null ? null
				: manager.findDefinition(Engine.id(name));
		return definition != null && sourceHash.equals(
				com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.sourceHash(definition.behaviorSource()));
	}

	public static MinecraftServer server() {
		return server;
	}

	private static volatile FeatureFailures.Sink serverSink;
	private static final String REMOTE_COMPILE = "compiling the live feature on a remote multiplayer client";

	/** The server's repair entry point, also used for failures that remote clients report. */
	public static void setRepairSink(FeatureFailures.Sink sink) {
		serverSink = sink;
		FeatureFailures.setServerSink(sink);
	}

	public static void setClientBridge(ClientBridge bridge) {
		clientBridge = bridge;
	}

	static ClientBridge clientBridge() {
		ClientBridge bridge = clientBridge;
		if (bridge == null) throw new IllegalStateException("The live client runtime is not installed");
		return bridge;
	}

	/** Contexts of currently enabled features, for the client runtime's tick, key, HUD, and message dispatch. */
	public static synchronized List<LiveFeatureContext> enabledContexts() {
		List<LiveFeatureContext> contexts = new ArrayList<>();
		for (Active active : ACTIVE.values()) {
			if (!active.failed && active.context.enabled()) contexts.add(active.context);
		}
		return contexts;
	}

	/**
	 * Writes every feature's changed {@code data()} now. Runs at the start of each world save (save-all, autosave,
	 * stop), so a crash loses no more live data than it loses world; the 5-second background save stays as well.
	 */
	public static void flushData() {
		List<LiveFeatureContext> contexts;
		synchronized (LiveRuntime.class) {
			contexts = new ArrayList<>(ACTIVE.size());
			for (Active active : ACTIVE.values()) contexts.add(active.context);
		}
		for (LiveFeatureContext context : contexts) {
			try {
				context.saveData();
			} catch (RuntimeException failure) {
				LiveLog.LOGGER.warn("Could not save live data for {}", context.name(), failure);
			}
		}
	}

	/**
	 * The server-side {@link Live} of generated content {@code name} for use from any of its callbacks: its enabled
	 * live feature's context, or (for content that is not a live feature) a facilities-only context created on first
	 * use and disabled with everything it made when the content's behavior is replaced or deleted.
	 */
	public static Live forContent(String name) {
		if (name == null || name.isEmpty()) throw new IllegalArgumentException("Live.of needs a content name");
		if (server == null) throw new IllegalStateException("Live.of(...) is server-side; this process runs no server");
		// Looked up before taking this class's lock: the registry calls reconcile while holding its own.
		DynamicBehavior behavior = com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry.behavior(name);
		return forContent(name, behavior);
	}

	static synchronized Live forContent(String name, DynamicBehavior behavior) {
		Active active = ACTIVE.get(name);
		if (active != null && active.side == Side.SERVER) {
			if (active.failed) throw new IllegalStateException("Live feature " + name + " is off after failures");
			return active.context;
		}
		if (behavior == null) throw new IllegalArgumentException("No loaded generated behavior named " + name);
		if (behavior instanceof LiveFeature) {
			throw new IllegalStateException("Live feature " + name + " is not enabled yet");
		}
		LiveFeatureContext context = new LiveFeatureContext(name, false, true);
		ACTIVE.put(name, new Active(Side.SERVER, behavior, context, false));
		return context;
	}

	public static synchronized LiveFeatureContext context(String name) {
		Active active = ACTIVE.get(name);
		return active == null || active.failed ? null : active.context;
	}

	/**
	 * Makes the enabled features of one side match {@code behaviors} (content name -> loaded singleton). A feature
	 * keeps running while its singleton is unchanged; a new singleton (a new version) replaces it.
	 */
	public static synchronized void reconcile(Side side, Map<String, ? extends DynamicBehavior> behaviors) {
		for (String name : List.copyOf(ACTIVE.keySet())) {
			Active active = ACTIVE.get(name);
			if (active.side != side) continue;
			DynamicBehavior wanted = behaviors.get(name);
			if (wanted != active.behavior) {
				ACTIVE.remove(name);
				disable(active);
			}
		}
		Map<String, LiveFeature> added = new LinkedHashMap<>();
		for (Map.Entry<String, ? extends DynamicBehavior> entry : behaviors.entrySet()) {
			if (!(entry.getValue() instanceof LiveFeature feature) || ACTIVE.containsKey(entry.getKey())) continue;
			added.put(entry.getKey(), feature);
		}
		if (added.size() > 1) {
			enableTogether(side, added);
		} else {
			added.forEach((name, feature) -> ACTIVE.put(name, enable(side, name, feature)));
		}
		HookManager.flushQuietly();
	}

	/**
	 * Enables many features with one patch of the hooked classes. Patching per feature retransformed a class like
	 * LivingEntity once for every feature hooking it, ~100-200 ms each on a client: a 15 s render-thread freeze for a
	 * catalog of 300 features. When the shared patch fails, the features are enabled again one at a time so only the
	 * feature whose hooks cannot be patched fails.
	 */
	private static void enableTogether(Side side, Map<String, LiveFeature> features) {
		long started = System.nanoTime();
		List<Active> enabled = new ArrayList<>();
		List<Long> enableNanos = new ArrayList<>();
		for (Map.Entry<String, LiveFeature> entry : features.entrySet()) {
			LiveFeatureContext context = new LiveFeatureContext(entry.getKey(), false);
			long featureStarted = System.nanoTime();
			try {
				entry.getValue().enable(context);
				enabled.add(new Active(side, entry.getValue(), context, false));
				enableNanos.add(System.nanoTime() - featureStarted);
			} catch (Throwable failure) {
				ACTIVE.put(entry.getKey(), failed(side, entry.getKey(), entry.getValue(), context, failure));
			}
		}
		try {
			HookManager.flush();
		} catch (RuntimeException patchFailure) {
			LiveLog.LOGGER.warn("Could not patch the hooks of {} live features together ({}); enabling them one at a time",
					enabled.size(), patchFailure.getMessage());
			for (Active active : enabled) disableContext(active.context);
			HookManager.flushQuietly();
			for (Active active : enabled) {
				String name = active.context.name();
				ACTIVE.put(name, enable(side, name, (LiveFeature) active.behavior));
			}
			return;
		}
		for (int index = 0; index < enabled.size(); index++) {
			Active active = enabled.get(index);
			ACTIVE.put(active.context.name(), active);
			LiveLog.LOGGER.info("Enabled live feature {} ({} hooks, {} ms)", active.context.name(),
					active.context.hookCount(), enableNanos.get(index) / 1_000_000);
		}
		LiveLog.LOGGER.info("Enabled {} live features on the {} side in {} ms", enabled.size(),
				side.name().toLowerCase(), (System.nanoTime() - started) / 1_000_000);
	}

	private static Active enable(Side side, String name, LiveFeature feature) {
		LiveFeatureContext context = new LiveFeatureContext(name, false);
		long started = System.nanoTime();
		try {
			feature.enable(context);
			HookManager.flush();
			LiveLog.LOGGER.info("Enabled live feature {} ({} hooks, {} ms)", name, context.hookCount(),
					(System.nanoTime() - started) / 1_000_000);
			return new Active(side, feature, context, false);
		} catch (Throwable failure) {
			return failed(side, name, feature, context, failure);
		}
	}

	private static Active failed(Side side, String name, LiveFeature feature, LiveFeatureContext context,
			Throwable failure) {
		if (agentUnavailable(failure)) {
			// The same environment fault for every hooking feature; no source change can fix it, so it is never sent
			// for repair. Features without hooks still run.
			if (AGENT_FAILURE_TOLD.compareAndSet(false, true)) {
				LiveLog.LOGGER.error("Live features that hook game code are off in this game: {}", failure.getMessage());
				String advice = LiveFailureTriage.noHookAgentAdvice();
				notifyOperators("Live features cannot run on this server: " + advice);
				ClientBridge bridge = clientBridge;
				if (bridge != null) bridge.tellPlayer("Live features cannot run on your game: " + advice);
			}
			LiveLog.LOGGER.warn("Live feature {} is off: live hooks are unavailable", name);
			disableContext(context);
			return new Active(side, feature, context, true);
		}
		LiveLog.LOGGER.error("Could not enable live feature {}", name, failure);
		FeatureFailures.report(name, "LiveFeature.enable (" + side.name().toLowerCase() + " side)", failure);
		notifyOperators("Live feature " + name + " could not be enabled: " + failure.getMessage());
		disableContext(context);
		return new Active(side, feature, context, true);
	}

	private static final java.util.concurrent.atomic.AtomicBoolean AGENT_FAILURE_TOLD =
			new java.util.concurrent.atomic.AtomicBoolean();

	static boolean agentUnavailable(Throwable failure) {
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof LiveInstrumentation.UnavailableException) return true;
			if (cause.getCause() == cause) break;
		}
		return false;
	}

	private static void disable(Active active) {
		if (!active.failed) LiveLog.LOGGER.info("Disabled live feature {}", active.context.name());
		disableContext(active.context);
	}

	private static void disableContext(LiveFeatureContext context) {
		context.disable();
		Object clientPart = context.clientPart();
		if (clientPart != null && clientBridge != null) clientBridge.disable(clientPart);
	}

	/**
	 * Runs {@code enable} against a recording {@link Live} that resolves every hook target but changes nothing.
	 * Returns the number of hooked method bodies; throws with a readable message when a target does not exist.
	 */
	public static int validate(String name, DynamicBehavior behavior) throws Exception {
		if (!(behavior instanceof LiveFeature feature)) return 0;
		LiveFeatureContext context = new LiveFeatureContext(name, true);
		feature.enable(context);
		return context.hookCount();
	}

	static void requestDisable(String name) {
		DISABLE_REQUESTS.add(name);
	}

	private static void tick(MinecraftServer current) {
		processDisableRequests();
		for (LiveFeatureContext context : enabledContexts()) context.serverTick(current);
	}

	/** Called from the client tick too, so a failing client-only feature is also switched off. */
	public static synchronized void processDisableRequests() {
		if (DISABLE_REQUESTS.isEmpty()) return;
		for (String name : List.copyOf(DISABLE_REQUESTS)) {
			DISABLE_REQUESTS.remove(name);
			Active active = ACTIVE.get(name);
			if (active == null || active.failed) continue;
			disableContext(active.context);
			ACTIVE.put(name, new Active(active.side, active.behavior, active.context, true));
		}
		HookManager.flushQuietly();
	}

	static void notifyOperators(String message) {
		MinecraftServer current = server;
		if (current == null) return;
		current.execute(() -> {
			List<ServerPlayer> operators = new ArrayList<>();
			for (ServerPlayer player : current.getPlayerList().getPlayers()) {
				if (current.getPlayerList().isOp(player.nameAndId()) || current.isSingleplayer()) operators.add(player);
			}
			LiveFeatureContext.notifyAll(operators, message);
		});
	}

	/** Names of enabled and failed features, for the status command. */
	public static synchronized Map<String, String> status() {
		Map<String, String> status = new HashMap<>();
		ACTIVE.forEach((name, active) -> status.put(name, active.failed ? "failed"
				: active.context.ambient() ? "callbacks only, " + active.side.name().toLowerCase()
				: active.context.hookCount() + " hooks, " + active.side.name().toLowerCase()));
		return status;
	}
}
