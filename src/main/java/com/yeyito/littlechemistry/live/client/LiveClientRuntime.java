package com.yeyito.littlechemistry.live.client;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.behavior.CompiledBehaviorCache;
import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.live.LiveFeatureContext;
import com.yeyito.littlechemistry.live.LiveRuntime;
import com.yeyito.littlechemistry.network.LiveMessagePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.CompoundTag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Client half of the live runtime: ticks, keys, HUD, server messages, and remote-client feature activation. */
public final class LiveClientRuntime {
	private static final ExecutorService COMPILER = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Little Chemistry live client compiler");
		thread.setDaemon(true);
		return thread;
	});
	/**
	 * Compiles behaviors missing from the disk cache in parallel, like the server's world load. Below normal priority
	 * and at most half the cores, so the game keeps rendering while a cold join compiles hundreds of features.
	 */
	private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
			Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)), runnable -> {
				Thread thread = new Thread(runnable, "Little Chemistry live client compile worker");
				thread.setDaemon(true);
				thread.setPriority(Thread.NORM_PRIORITY - 1);
				thread.setContextClassLoader(LiveClientRuntime.class.getClassLoader());
				return thread;
			});
	private static volatile CompiledBehaviorCache diskCache;
	private static boolean pruned;
	/** Behavior source -> compiled singleton, so an unchanged definition keeps its running feature. */
	private static final Map<String, DynamicBehavior> COMPILED = new ConcurrentHashMap<>();
	/** Content name -> hash of the behavior source this client runs, sent with failure reports. */
	private static final Map<String, String> RUNNING_HASHES = new ConcurrentHashMap<>();
	private static long catalogGeneration;
	/** Environment faults (no jdk.attach, broken class path) go to the server once per session, not per feature. */
	private static final com.yeyito.littlechemistry.live.LiveFailureTriage.SessionReports SESSION_REPORTS =
			new com.yeyito.littlechemistry.live.LiveFailureTriage.SessionReports();
	/** Messages for the local player that arrived before the player existed. */
	private static final List<net.minecraft.network.chat.Component> PENDING_MESSAGES = new CopyOnWriteArrayList<>();

	private LiveClientRuntime() {
	}

	public static void initialize() {
		com.yeyito.littlechemistry.live.LiveHooks.setClientThread(Thread.currentThread());
		com.yeyito.littlechemistry.live.FeatureFailures.setClientSink((name, report) -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> {
				if (client.getConnection() != null && !client.hasSingleplayerServer()
						&& SESSION_REPORTS.shouldSend(report)) {
					ClientPlayNetworking.send(new com.yeyito.littlechemistry.network.LiveFailurePayload(name, report,
							RUNNING_HASHES.getOrDefault(name, "")));
				}
			});
		});
		LiveRuntime.setClientBridge(new LiveRuntime.ClientBridge() {
			@Override
			public Object create(LiveFeatureContext context, boolean validationOnly) {
				return new Part(context, validationOnly);
			}

			@Override
			public void disable(Object clientPart) {
				((Part) clientPart).clear();
			}

			@Override
			public void tellPlayer(String message) {
				Minecraft client = Minecraft.getInstance();
				net.minecraft.network.chat.Component text = net.minecraft.network.chat.Component.literal(
						com.yeyito.littlechemistry.host.LcRuntime.prefixText() + message).withStyle(net.minecraft.ChatFormatting.RED);
				client.execute(() -> {
					if (client.player != null) client.player.sendSystemMessage(text);
					else PENDING_MESSAGES.add(text);
				});
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(LiveClientRuntime::tick);
		HudElementRegistry.addLast(Engine.id("live_features"), LiveClientRuntime::drawHud);
		ClientPlayNetworking.registerGlobalReceiver(LiveMessagePayload.TYPE, (payload, context) -> {
			LiveFeatureContext feature = LiveRuntime.context(payload.feature());
			if (feature != null && clientPart(feature) instanceof Part part) {
				part.receive(payload.channel(), payload.message());
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.LocalTimePayload.TYPE,
				(payload, context) -> com.yeyito.littlechemistry.live.LocalTime.accept(payload));
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			com.yeyito.littlechemistry.live.LocalTime.clearClient();
			catalogGeneration++;
			RUNNING_HASHES.clear();
			SESSION_REPORTS.reset();
			LiveRuntime.reconcile(LiveRuntime.Side.CLIENT, Map.of());
		});
	}

	/**
	 * A remote multiplayer client compiles the live features of the definitions it received; with an integrated
	 * server the server side already runs them in this process. {@code sources} maps each live definition's name to
	 * its behavior source (worked out off the render thread); unchanged sources keep their running feature.
	 */
	public static void catalogApplied(Minecraft client, Map<String, String> sources) {
		if (client.hasSingleplayerServer()) return;
		long generation = ++catalogGeneration;
		COMPILER.execute(() -> {
			long started = System.nanoTime();
			Map<String, java.util.concurrent.Future<DynamicBehavior>> pending = new HashMap<>();
			int[] fromDisk = {0};
			sources.forEach((name, source) -> {
				if (COMPILED.containsKey(source) || pending.containsKey(source)) return;
				pending.put(source, WORKERS.submit(() -> {
					DynamicBehaviorCompiler.Compiled compiled = cache().load(source);
					if (compiled != null) {
						synchronized (fromDisk) {
							fromDisk[0]++;
						}
					} else {
						compiled = DynamicBehaviorCompiler.compile(source);
						cache().store(source, compiled.classFiles());
					}
					return instantiate(compiled);
				}));
			});
			Map<String, RuntimeException> compileErrors = new HashMap<>();
			pending.forEach((source, future) -> {
				try {
					COMPILED.putIfAbsent(source, future.get());
				} catch (java.util.concurrent.ExecutionException error) {
					compileErrors.put(source, error.getCause() instanceof RuntimeException runtime ? runtime
							: new IllegalStateException(String.valueOf(error.getCause()), error.getCause()));
				} catch (InterruptedException error) {
					Thread.currentThread().interrupt();
					compileErrors.put(source, new IllegalStateException("Interrupted", error));
				}
			});
			if (!pending.isEmpty()) {
				Engine.LOGGER.info("Prepared {} live features on this client in {} ms ({} from the class cache)",
						pending.size(), (System.nanoTime() - started) / 1_000_000, fromDisk[0]);
			}
			if (!pruned) {
				pruned = true;
				cache().prune(java.time.Duration.ofDays(30));
			}
			Map<String, DynamicBehavior> behaviors = new HashMap<>();
			List<String> failed = new java.util.ArrayList<>();
			boolean[] brokenClasspath = {false};
			sources.forEach((name, source) -> {
				try {
					RuntimeException compileError = compileErrors.get(source);
					if (compileError != null) throw compileError;
					DynamicBehavior behavior = COMPILED.get(source);
					if (behavior == null) throw new IllegalStateException("No compiled behavior for " + name);
					behaviors.put(name, behavior);
				} catch (RuntimeException error) {
					// Not reported for repair: the server already compiled and verified this exact source, so a
					// failure here is this client's environment, and "repairing" correct code only churns it.
					Engine.LOGGER.error("Could not compile live feature {} on this client", name, error);
					failed.add(name);
					if (com.yeyito.littlechemistry.live.LiveFailureTriage.isEnvironmentFault(
							com.yeyito.littlechemistry.live.LiveFailureTriage.classify(String.valueOf(error.getMessage())))) {
						brokenClasspath[0] = true;
					}
				}
			});
			client.execute(() -> {
				if (!failed.isEmpty() && client.player != null) {
					String names = failed.size() + " live feature" + (failed.size() == 1 ? "" : "s") + " ("
							+ String.join(", ", failed.stream().limit(4).toList()) + (failed.size() > 4 ? ", …" : "") + ")";
					client.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(brokenClasspath[0]
									? com.yeyito.littlechemistry.host.LcRuntime.prefixText() + "Could not run " + names + ": "
											+ com.yeyito.littlechemistry.live.LiveFailureTriage.brokenClasspathAdvice()
									: com.yeyito.littlechemistry.host.LcRuntime.prefixText() + "This client could not compile " + names
											+ "; restart the game. Details are in the log.")
							.withStyle(net.minecraft.ChatFormatting.RED));
				}
				if (generation == catalogGeneration && !client.hasSingleplayerServer()) {
					RUNNING_HASHES.clear();
					behaviors.keySet().forEach(name -> RUNNING_HASHES.put(name,
							DynamicBehaviorSource.sourceHash(sources.get(name))));
					LiveRuntime.reconcile(LiveRuntime.Side.CLIENT, behaviors);
				}
			});
		});
	}

	private static DynamicBehavior instantiate(DynamicBehaviorCompiler.Compiled compiled) {
		try {
			return compiled.constructor().newInstance();
		} catch (ReflectiveOperationException error) {
			throw new IllegalStateException("Could not construct live feature: " + error.getMessage(), error);
		}
	}

	private static CompiledBehaviorCache cache() {
		CompiledBehaviorCache cache = diskCache;
		if (cache == null) {
			synchronized (LiveClientRuntime.class) {
				cache = diskCache;
				if (cache == null) {
					FabricLoader loader = FabricLoader.getInstance();
					cache = new CompiledBehaviorCache(RuntimeStorage.gameCacheDir()
							.resolve("client-behaviors").toAbsolutePath().normalize(), environment(loader));
					diskCache = cache;
				}
			}
		}
		return cache;
	}

	static String environment(FabricLoader loader) {
		return CompiledBehaviorCache.environment(loader);
	}

	private static Object clientPart(LiveFeatureContext context) {
		try {
			return context.client();
		} catch (IllegalStateException unavailable) {
			return null;
		}
	}

	private static void tick(Minecraft client) {
		if (client.player != null && !PENDING_MESSAGES.isEmpty()) {
			PENDING_MESSAGES.forEach(client.player::sendSystemMessage);
			PENDING_MESSAGES.clear();
		}
		if (!client.hasSingleplayerServer()) LiveRuntime.processDisableRequests();
		boolean inWorld = client.player != null && client.gui.screen() == null;
		for (LiveFeatureContext context : LiveRuntime.enabledContexts()) {
			if (clientPart(context) instanceof Part part) part.tick(client, inWorld);
		}
	}

	private static void drawHud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		for (LiveFeatureContext context : LiveRuntime.enabledContexts()) {
			if (clientPart(context) instanceof Part part) part.draw(graphics, delta);
		}
	}

	private static final class Part implements ClientLive {
		private final LiveFeatureContext context;
		private final boolean validationOnly;
		private final List<Consumer<Minecraft>> ticks = new CopyOnWriteArrayList<>();
		private final List<KeyPress> keys = new CopyOnWriteArrayList<>();
		private final List<HudDrawer> drawers = new CopyOnWriteArrayList<>();
		private final Map<String, Consumer<CompoundTag>> messages = new ConcurrentHashMap<>();

		Part(LiveFeatureContext context, boolean validationOnly) {
			this.context = context;
			this.validationOnly = validationOnly;
		}

		@Override
		public void onTick(Consumer<Minecraft> handler) {
			if (handler == null) throw new IllegalArgumentException("Tick handler is null");
			if (!validationOnly) ticks.add(handler);
		}

		@Override
		public void onKeyPress(int key, Runnable handler) {
			if (handler == null) throw new IllegalArgumentException("Key handler is null");
			if (key <= 0 || key >= 512) throw new IllegalArgumentException("Key " + key
					+ " is not an SDL scancode; use com.mojang.blaze3d.platform.InputConstants.KEY_* constants");
			if (!validationOnly) keys.add(new KeyPress(key, handler));
		}

		@Override
		public boolean isKeyDown(int key) {
			Minecraft client = Minecraft.getInstance();
			return client.gui.screen() == null && key > 0 && key < 512 && InputConstants.isKeyDown(key);
		}

		@Override
		public void hud(HudDrawer drawer) {
			if (drawer == null) throw new IllegalArgumentException("HUD drawer is null");
			if (!validationOnly) drawers.add(drawer);
		}

		@Override
		public void sendToServer(String channel, CompoundTag message) {
			if (validationOnly || Minecraft.getInstance().getConnection() == null) return;
			ClientPlayNetworking.send(new LiveMessagePayload(context.name(), channel,
					message == null ? new CompoundTag() : message));
		}

		@Override
		public void onServerMessage(String channel, Consumer<CompoundTag> handler) {
			if (handler == null) throw new IllegalArgumentException("Message handler is null");
			if (!validationOnly) messages.put(channel, handler);
		}

		void tick(Minecraft client, boolean inWorld) {
			if (!context.enabled()) return;
			for (Consumer<Minecraft> handler : ticks) {
				try {
					handler.accept(client);
				} catch (Throwable failure) {
					context.reportFailure(null, failure);
				}
			}
			for (KeyPress key : keys) {
				boolean down = inWorld && InputConstants.isKeyDown(key.key);
				if (down && !key.wasDown) {
					try {
						key.handler.run();
					} catch (Throwable failure) {
						context.reportFailure(null, failure);
					}
				}
				key.wasDown = down;
			}
		}

		void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
			if (!context.enabled()) return;
			for (HudDrawer drawer : drawers) {
				HudDrawState.Mark mark = HudDrawState.mark(graphics);
				try {
					drawer.draw(graphics, delta);
					// A push without its pop (no exception) is fixed the same way, silently.
					if (!HudDrawState.balanced(graphics, mark)) HudDrawState.restore(graphics, mark);
				} catch (Throwable failure) {
					// A drawer that threw between push and pop would leave every later HUD element transformed or clipped.
					HudDrawState.restore(graphics, mark);
					context.reportFailure(null, failure);
				}
			}
		}

		void receive(String channel, CompoundTag message) {
			Consumer<CompoundTag> handler = messages.get(channel);
			if (handler == null || !context.enabled()) return;
			try {
				handler.accept(message);
			} catch (Throwable failure) {
				context.reportFailure(null, failure);
			}
		}

		void clear() {
			ticks.clear();
			keys.clear();
			drawers.clear();
			messages.clear();
		}
	}

	private static final class KeyPress {
		final int key;
		final Runnable handler;
		boolean wasDown;

		KeyPress(int key, Runnable handler) {
			this.key = key;
			this.handler = handler;
		}
	}
}
