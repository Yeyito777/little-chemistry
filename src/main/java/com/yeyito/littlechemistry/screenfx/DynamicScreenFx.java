package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.network.ScreenFxPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plays a generated definition's screen effect presets ({@link DynamicFxSpec#effects()} with the {@code played}
 * trigger) on players' screens. Call from server behavior with the context's definition and a literal effect id:
 *
 * <pre>{@code
 * DynamicScreenFx.playAround(context.level(), context.definition(), "blast", x, y, z, 12);
 * DynamicScreenFx.play(context.player(), context.definition(), "charge");
 * }</pre>
 *
 * Unknown ids are logged once and ignored. Each player accepts at most 8 plays of one effect per second.
 */
public final class DynamicScreenFx {
	private static final Set<String> warned = ConcurrentHashMap.newKeySet();
	private static final Map<String, long[]> recentPlays = new ConcurrentHashMap<>();
	private static final int MAX_PLAYS_PER_SECOND = 8;
	private static volatile LocalSink localSink;

	private DynamicScreenFx() {
	}

	/** Client half registered by the client entrypoint: plays an effect on this machine's screen. */
	public interface LocalSink {
		void play(String content, String effect, float intensity, boolean stop);
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ScreenFxPayload.TYPE, ScreenFxPayload.CODEC);
	}

	public static void setLocalSink(LocalSink sink) {
		localSink = sink;
	}

	/** Plays the effect at full strength on one player's screen; returns whether it was sent. */
	public static boolean play(ServerPlayer player, DynamicContentDefinition definition, String effectId) {
		return play(player, definition, effectId, 1.0F);
	}

	/** Plays the effect on one player's screen with every layer scaled by {@code intensity} (0..1). */
	public static boolean play(ServerPlayer player, DynamicContentDefinition definition, String effectId,
			float intensity) {
		if (player == null) throw new IllegalArgumentException("Player is required");
		if (!Float.isFinite(intensity) || intensity < 0 || intensity > 1) {
			throw new IllegalArgumentException("Screen effect intensity must be 0..1");
		}
		if (intensity <= 0.001F || !playable(definition, effectId)) return false;
		if (!ServerPlayNetworking.canSend(player, ScreenFxPayload.TYPE)) return false;
		if (!admit(player, definition.name(), effectId, player.level().getGameTime())) return false;
		ServerPlayNetworking.send(player, new ScreenFxPayload(definition.name(), effectId, intensity, false));
		return true;
	}

	/** {@link #play(ServerPlayer, DynamicContentDefinition, String)} by content name (e.g. from a live feature). */
	public static boolean play(ServerPlayer player, String contentName, String effectId) {
		return play(player, DynamicContentCatalog.find(contentName), effectId, 1.0F);
	}

	/**
	 * Plays the effect for every player within {@code radius} blocks (1..128) of a point in that level, at full strength
	 * on the spot and fading linearly to nothing at the radius. Returns the number of players reached.
	 */
	public static int playAround(ServerLevel level, DynamicContentDefinition definition, String effectId,
			double x, double y, double z, double radius) {
		if (level == null) throw new IllegalArgumentException("Level is required");
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !(radius >= 1 && radius <= 128)) {
			throw new IllegalArgumentException("Screen effect position must be finite and radius 1..128");
		}
		if (!playable(definition, effectId)) return 0;
		int reached = 0;
		for (ServerPlayer player : level.players()) {
			double feet = player.distanceToSqr(x, y, z);
			double dx = player.getX() - x, dy = player.getEyeY() - y, dz = player.getZ() - z;
			double nearest = Math.sqrt(Math.min(feet, dx * dx + dy * dy + dz * dz));
			if (nearest > radius) continue;
			float intensity = (float) Math.max(0.0, Math.min(1.0, 1.0 - nearest / radius));
			if (play(player, definition, effectId, intensity)) reached++;
		}
		return reached;
	}

	/** Fades out an effect still running on the player's screen (over its release). */
	public static void stop(ServerPlayer player, DynamicContentDefinition definition, String effectId) {
		if (player == null || definition == null || definition.fx().effect(effectId) == null) return;
		if (!ServerPlayNetworking.canSend(player, ScreenFxPayload.TYPE)) return;
		ServerPlayNetworking.send(player, new ScreenFxPayload(definition.name(), effectId, 0, true));
	}

	/**
	 * Client-side: plays the effect on this machine's own screen, for client halves of live features (key presses,
	 * client ticks). Does nothing on a dedicated server.
	 */
	public static void playLocal(String contentName, String effectId, float intensity) {
		LocalSink sink = localSink;
		if (sink != null && intensity > 0) sink.play(contentName, effectId, Math.min(1, intensity), false);
	}

	static boolean playable(DynamicContentDefinition definition, String effectId) {
		DynamicScreenEffect effect = definition == null ? null : definition.fx().effect(effectId);
		if (effect != null && !effect.trigger().sustained()) return true;
		String key = (definition == null ? "<missing definition>" : definition.name()) + ":" + effectId;
		if (warned.add(key)) {
			LittleChemistry.LOGGER.warn(effect == null
					? "Generated behavior played undefined screen effect {}"
					: "Generated behavior played screen effect {}, which runs from its state trigger, not play()", key);
		}
		return false;
	}

	/** Sliding one-second window per player and effect. */
	static boolean admit(ServerPlayer player, String content, String effect, long gameTime) {
		String key = player.getUUID() + "|" + content + "|" + effect;
		long[] times = recentPlays.computeIfAbsent(key, ignored -> new long[MAX_PLAYS_PER_SECOND]);
		synchronized (times) {
			int oldest = 0;
			for (int index = 1; index < times.length; index++) if (times[index] < times[oldest]) oldest = index;
			if (times[oldest] != 0 && gameTime - times[oldest] < 20) return false;
			times[oldest] = gameTime == 0 ? 1 : gameTime;
		}
		if (recentPlays.size() > 4096) recentPlays.clear();
		return true;
	}
}
