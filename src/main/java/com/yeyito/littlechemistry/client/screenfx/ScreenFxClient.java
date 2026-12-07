package com.yeyito.littlechemistry.client.screenfx;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import com.yeyito.littlechemistry.network.ScreenFxPayload;
import com.yeyito.littlechemistry.screenfx.DynamicFxTrigger;
import com.yeyito.littlechemistry.screenfx.DynamicScreenEffect;
import com.yeyito.littlechemistry.screenfx.DynamicScreenFx;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Client half of screen effects: runs played presets (from the server or {@code playLocal}), keeps state-triggered
 * presets in step with the viewer each tick, and mixes everything into one {@link ScreenFxMixer.Frame} per rendered
 * frame that the camera, fog, post-shader and HUD hooks read.
 */
public final class ScreenFxClient {
	private static final int MAX_PLAYED = 32;
	private static final List<Running> played = new ArrayList<>();
	private static final Map<String, Running> sustained = new HashMap<>();
	private static final Map<String, Optional<Holder.Reference<MobEffect>>> mobEffects = new HashMap<>();
	private static final ScreenFxMixer.FlashLimiter flashes = new ScreenFxMixer.FlashLimiter();
	private static List<DynamicContentDefinition> catalogSeen;
	private static List<Watched> watched = List.of();
	private static volatile ScreenFxMixer.Frame frame = ScreenFxMixer.Frame.NEUTRAL;
	private static double lastFrameTime = -1;
	private static long seeds = 1;
	private static final List<java.util.function.Supplier<ScreenFxMixer.Layer>> extraLayers =
			new java.util.concurrent.CopyOnWriteArrayList<>();

	private ScreenFxClient() {
	}

	private static final class Running {
		final String content;
		final DynamicScreenEffect effect;
		final float intensity;
		final double start;
		final long seed;
		double stopAt = -1;
		float stopFrom;
		float level;
		boolean active;

		Running(String content, DynamicScreenEffect effect, float intensity, double start, long seed) {
			this.content = content;
			this.effect = effect;
			this.intensity = intensity;
			this.start = start;
			this.seed = seed;
		}
	}

	private record Watched(DynamicContentDefinition definition, DynamicScreenEffect effect) {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(ScreenFxPayload.TYPE, (payload, context) ->
				context.client().execute(() -> accept(payload.content(), payload.effect(), payload.intensity(),
						payload.stop())));
		DynamicScreenFx.setLocalSink((content, effect, intensity, stop) ->
				Minecraft.getInstance().execute(() -> accept(content, effect, intensity, stop)));
		ClientTickEvents.END_CLIENT_TICK.register(ScreenFxClient::tick);
		com.yeyito.littlechemistry.client.ClientDisconnect.register(ScreenFxClient::clear);
		HudElementRegistry.addFirst(LittleChemistry.id("screen_fx"), ScreenFxHud::draw);
	}

	/**
	 * Adds a source of one more layer per frame (null when idle), mixed like any running effect: a dimension's
	 * atmosphere look uses it for its tint, vignette, and grade.
	 */
	public static void addLayerSource(java.util.function.Supplier<ScreenFxMixer.Layer> source) {
		extraLayers.add(source);
	}

	/** The mixed effects for the frame being rendered. */
	public static ScreenFxMixer.Frame frame() {
		return frame;
	}

	/** Seconds on the effect clock (real time, so effects run on while the game is paused). */
	public static double now() {
		return Util.getMillis() / 1000.0;
	}

	static void accept(String content, String effectId, float intensity, boolean stop) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(content);
		DynamicScreenEffect effect = definition == null ? null : definition.fx().effect(effectId);
		if (effect == null || effect.trigger().sustained()) return;
		double now = now();
		if (stop) {
			for (Running running : played) {
				if (running.content.equals(content) && running.effect.id().equals(effectId) && running.stopAt < 0) {
					running.stopFrom = Math.max(0, ScreenFxMixer.played(effect, (float) (now - running.start)));
					running.stopAt = now;
				}
			}
			return;
		}
		float scale = Math.max(0, Math.min(1, intensity));
		if (ScreenFxMixer.isFlash(effect)) scale *= flashes.admit(now);
		if (played.size() >= MAX_PLAYED) played.removeFirst();
		played.add(new Running(content, effect, scale, now, seeds++));
	}

	/** Recomputes the frame once per rendered frame, before the camera is set up. */
	public static void beginFrame() {
		double now = now();
		float seconds = lastFrameTime < 0 ? 0 : (float) Math.min(0.25, Math.max(0, now - lastFrameTime));
		lastFrameTime = now;
		ScreenFxMixer.Layer extra = null;
		List<ScreenFxMixer.Layer> extras = null;
		for (java.util.function.Supplier<ScreenFxMixer.Layer> source : extraLayers) {
			ScreenFxMixer.Layer layer = source.get();
			if (layer == null) continue;
			if (extra == null) extra = layer;
			else {
				if (extras == null) extras = new ArrayList<>(2);
				extras.add(layer);
			}
		}
		if (played.isEmpty() && sustained.isEmpty() && extra == null) {
			frame = ScreenFxMixer.Frame.NEUTRAL;
			return;
		}
		List<ScreenFxMixer.Layer> layers = new ArrayList<>(played.size() + sustained.size() + 1);
		if (extra != null) layers.add(extra);
		if (extras != null) layers.addAll(extras);
		Iterator<Running> iterator = played.iterator();
		while (iterator.hasNext()) {
			Running running = iterator.next();
			float envelope;
			if (running.stopAt >= 0) {
				float release = running.effect.release();
				float t = (float) (now - running.stopAt);
				envelope = release <= 0 || t >= release ? -1 : running.stopFrom * ScreenFxMixer.smooth(1 - t / release);
			} else {
				envelope = ScreenFxMixer.played(running.effect, (float) (now - running.start));
			}
			if (envelope < 0) {
				iterator.remove();
				continue;
			}
			layers.add(new ScreenFxMixer.Layer(running.content, running.effect, envelope * running.intensity,
					running.seed));
		}
		Iterator<Running> held = sustained.values().iterator();
		while (held.hasNext()) {
			Running running = held.next();
			running.level = ScreenFxMixer.sustained(running.effect, running.level, running.active, seconds);
			if (running.level <= 0 && !running.active) {
				held.remove();
				continue;
			}
			layers.add(new ScreenFxMixer.Layer(running.content, running.effect,
					ScreenFxMixer.smooth(running.level), running.seed));
		}
		Minecraft client = Minecraft.getInstance();
		float motion = client.options.screenEffectScale().get().floatValue();
		float fov = client.options.fovEffectScale().get().floatValue();
		frame = ScreenFxMixer.mix(layers, now, motion, fov);
	}

	private static void tick(Minecraft client) {
		if (client.level == null || client.player == null) {
			if (!played.isEmpty() || !sustained.isEmpty()) clear();
			return;
		}
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog != catalogSeen) {
			catalogSeen = catalog;
			List<Watched> next = new ArrayList<>();
			for (DynamicContentDefinition definition : catalog) {
				for (DynamicScreenEffect effect : definition.fx().effects()) {
					if (effect.trigger().sustained()) next.add(new Watched(definition, effect));
				}
			}
			watched = List.copyOf(next);
			// Played effects whose definition was deleted or replaced stop at once; overlays they drew are gone.
			played.removeIf(running -> {
				DynamicContentDefinition current = DynamicContentCatalog.find(running.content);
				return current == null || current.fx().effect(running.effect.id()) == null;
			});
		}
		for (Running running : sustained.values()) running.active = false;
		if (watched.isEmpty()) return;
		LivingEntity viewer = client.getCameraEntity() instanceof LivingEntity living ? living : client.player;
		int cameraFluidSlot = cameraFluidSlot(client);
		for (Watched entry : watched) {
			if (!holds(viewer, entry.definition(), entry.effect().trigger(), cameraFluidSlot)) continue;
			String key = entry.definition().name() + "|" + entry.effect().id();
			Running running = sustained.get(key);
			if (running == null || running.effect != entry.effect()) {
				float level = running == null ? 0 : running.level;
				running = new Running(entry.definition().name(), entry.effect(), 1, now(), seeds++);
				running.level = level;
				sustained.put(key, running);
			}
			running.active = true;
		}
	}

	private static boolean holds(LivingEntity viewer, DynamicContentDefinition definition, DynamicFxTrigger trigger,
			int cameraFluidSlot) {
		String name = definition.name();
		return switch (trigger.kind()) {
			case PLAYED -> false;
			case HELD -> is(viewer.getMainHandItem(), name) || is(viewer.getOffhandItem(), name);
			case MAIN_HAND -> is(viewer.getMainHandItem(), name);
			case USING -> viewer.isUsingItem() && is(viewer.getUseItem(), name);
			case WORN -> is(viewer.getItemBySlot(EquipmentSlot.HEAD), name)
					|| is(viewer.getItemBySlot(EquipmentSlot.CHEST), name)
					|| is(viewer.getItemBySlot(EquipmentSlot.LEGS), name)
					|| is(viewer.getItemBySlot(EquipmentSlot.FEET), name);
			case IN_FLUID -> definition.fluid() != null && cameraFluidSlot >= 0
					&& definition.fluid().slot() == cameraFluidSlot;
			case EFFECT -> mobEffect(trigger.effect()).map(viewer::hasEffect).orElse(false);
		};
	}

	private static boolean is(ItemStack stack, String name) {
		if (stack.isEmpty()) return false;
		Identifier id = stack.get(DynamicContentObjects.CONTENT_ID);
		return id != null && LittleChemistry.MOD_ID.equals(id.getNamespace()) && id.getPath().equals(name);
	}

	private static Optional<Holder.Reference<MobEffect>> mobEffect(String id) {
		return mobEffects.computeIfAbsent(id, key -> {
			Identifier parsed = Identifier.tryParse(key);
			return parsed == null ? Optional.empty() : BuiltInRegistries.MOB_EFFECT.get(parsed);
		});
	}

	/** The generated fluid slot the camera is submerged in, or -1. */
	private static int cameraFluidSlot(Minecraft client) {
		if (client.gameRenderer == null) return -1;
		Camera camera = client.gameRenderer.mainCamera();
		if (camera == null || camera.entity() == null) return -1;
		Vec3 position = camera.position();
		BlockPos block = BlockPos.containing(position);
		FluidState state = client.level.getFluidState(block);
		int slot = DynamicFluids.slotOf(state.getType());
		if (slot < 0 || position.y >= block.getY() + state.getHeightForCamera(client.level, block)) return -1;
		return slot;
	}

	public static void clear() {
		played.clear();
		sustained.clear();
		mobEffects.clear();
		catalogSeen = null;
		watched = List.of();
		frame = ScreenFxMixer.Frame.NEUTRAL;
		ScreenFxHud.clearTextures();
	}
}
