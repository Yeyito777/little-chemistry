package com.yeyito.littlechemistry.live.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.live.LiveFeatureContext;
import com.yeyito.littlechemistry.live.LiveRuntime;
import com.yeyito.littlechemistry.network.LiveMessagePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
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
	/** Behavior source -> compiled singleton, so an unchanged definition keeps its running feature. */
	private static final Map<String, DynamicBehavior> COMPILED = new ConcurrentHashMap<>();
	/** Content name -> hash of the behavior source this client runs, sent with failure reports. */
	private static final Map<String, String> RUNNING_HASHES = new ConcurrentHashMap<>();
	private static long catalogGeneration;

	private LiveClientRuntime() {
	}

	public static void initialize() {
		com.yeyito.littlechemistry.live.LiveHooks.setClientThread(Thread.currentThread());
		com.yeyito.littlechemistry.live.FeatureFailures.setClientSink((name, report) -> {
			Minecraft client = Minecraft.getInstance();
			client.execute(() -> {
				if (client.getConnection() != null && !client.hasSingleplayerServer()) {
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
		});
		ClientTickEvents.END_CLIENT_TICK.register(LiveClientRuntime::tick);
		HudElementRegistry.addLast(LittleChemistry.id("live_features"), LiveClientRuntime::drawHud);
		ClientPlayNetworking.registerGlobalReceiver(LiveMessagePayload.TYPE, (payload, context) -> {
			LiveFeatureContext feature = LiveRuntime.context(payload.feature());
			if (feature != null && clientPart(feature) instanceof Part part) {
				part.receive(payload.channel(), payload.message());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			catalogGeneration++;
			RUNNING_HASHES.clear();
			LiveRuntime.reconcile(LiveRuntime.Side.CLIENT, Map.of());
		});
	}

	/**
	 * A remote multiplayer client compiles the live features of the definitions it received; with an integrated
	 * server the server side already runs them in this process.
	 */
	public static void catalogApplied(Minecraft client, List<DynamicContentDefinition> definitions) {
		if (client.hasSingleplayerServer()) return;
		long generation = ++catalogGeneration;
		Map<String, String> sources = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			if (DynamicBehaviorSource.capabilities(definition.behaviorSource()).contains(DynamicBehaviorCapability.LIVE)) {
				sources.put(definition.name(), definition.behaviorSource());
			}
		}
		COMPILER.execute(() -> {
			Map<String, DynamicBehavior> behaviors = new HashMap<>();
			List<String> failed = new java.util.ArrayList<>();
			boolean[] brokenClasspath = {false};
			sources.forEach((name, source) -> {
				try {
					behaviors.put(name, COMPILED.computeIfAbsent(source, LiveClientRuntime::instantiate));
				} catch (RuntimeException error) {
					// Not reported for repair: the server already compiled and verified this exact source, so a
					// failure here is this client's environment, and "repairing" correct code only churns it.
					LittleChemistry.LOGGER.error("Could not compile live feature {} on this client", name, error);
					failed.add(name);
					if (com.yeyito.littlechemistry.live.LiveFailureTriage.classify(String.valueOf(error.getMessage()))
							== com.yeyito.littlechemistry.live.LiveFailureTriage.Verdict.BROKEN_CLASSPATH) {
						brokenClasspath[0] = true;
					}
				}
			});
			client.execute(() -> {
				if (!failed.isEmpty() && client.player != null) {
					String names = failed.size() + " live feature" + (failed.size() == 1 ? "" : "s") + " ("
							+ String.join(", ", failed.stream().limit(4).toList()) + (failed.size() > 4 ? ", …" : "") + ")";
					client.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(brokenClasspath[0]
									? "[Little Chemistry] Could not run " + names + ": "
											+ com.yeyito.littlechemistry.live.LiveFailureTriage.brokenClasspathAdvice()
									: "[Little Chemistry] This client could not compile " + names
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

	private static DynamicBehavior instantiate(String source) {
		try {
			return DynamicBehaviorCompiler.compile(source).constructor().newInstance();
		} catch (ReflectiveOperationException error) {
			throw new IllegalStateException("Could not construct live feature: " + error.getMessage(), error);
		}
	}

	private static Object clientPart(LiveFeatureContext context) {
		try {
			return context.client();
		} catch (IllegalStateException unavailable) {
			return null;
		}
	}

	private static void tick(Minecraft client) {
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
				try {
					drawer.draw(graphics, delta);
				} catch (Throwable failure) {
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
