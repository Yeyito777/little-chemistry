package com.yeyito.littlechemistry.renderfx;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBeamKind;
import com.yeyito.littlechemistry.content.DynamicBeamStyle;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Server API through which generated behavior starts beams, arcs, ropes and trails declared in its content's
 * {@code DynamicRenderFx} beam styles. Every player within {@link #RANGE} blocks of an endpoint sees it, including
 * players who arrive while it still runs; clients draw it, so a beam costs one small packet per viewer.
 *
 * <pre>{@code
 * int handle = DynamicBeams.beam(level, definition, "zap", BeamEndpoint.at(coilPos).offset(0, 0.9, 0),
 *         BeamEndpoint.at(target, BeamEndpoint.Anchor.CENTER), 8);
 * DynamicBeams.stop(level, handle);
 * }</pre>
 */
public final class DynamicBeams {
	public static final double RANGE = 96.0;
	public static final int MAX_ACTIVE_PER_LEVEL = 256;
	private static final Map<ServerLevel, Map<Integer, Active>> ACTIVE = new WeakHashMap<>();
	private static int nextHandle = 1;
	private static final Set<String> warned = new HashSet<>();

	private DynamicBeams() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(RenderFxPayload.TYPE, RenderFxPayload.CODEC);
		ServerTickEvents.END_LEVEL_TICK.register(DynamicBeams::tick);
	}

	/** Draws {@code style} between two endpoints for the style's own duration; returns a handle for {@link #stop}. */
	public static int beam(ServerLevel level, DynamicContentDefinition content, String style, BeamEndpoint from,
			BeamEndpoint to) {
		return beam(level, content, style, from, to, -1);
	}

	/** Same with an explicit lifetime: 1-6000 ticks, or 0 until {@link #stop} (or an entity endpoint is gone). */
	public static synchronized int beam(ServerLevel level, DynamicContentDefinition content, String style,
			BeamEndpoint from, BeamEndpoint to, int durationTicks) {
		DynamicBeamStyle declared = style(content, style);
		if (declared.kind() == DynamicBeamKind.TRAIL) {
			throw new IllegalArgumentException("Beam style '" + style + "' is a trail; start it with DynamicBeams.trail");
		}
		return start(level, content, declared, from, to, durationTicks);
	}

	/** Content looked up by name (for live features: {@code live.name()}). */
	public static int beam(ServerLevel level, String content, String style, BeamEndpoint from, BeamEndpoint to,
			int durationTicks) {
		return beam(level, definition(content), style, from, to, durationTicks);
	}

	/** Leaves the trail style's ribbon behind {@code entity} at {@code anchor}; returns a handle for {@link #stop}. */
	public static synchronized int trail(ServerLevel level, DynamicContentDefinition content, String style, Entity entity,
			BeamEndpoint.Anchor anchor, int durationTicks) {
		DynamicBeamStyle declared = style(content, style);
		if (declared.kind() != DynamicBeamKind.TRAIL) {
			throw new IllegalArgumentException("Beam style '" + style + "' is a " + declared.kind().serializedName()
					+ ", not a trail; start it with DynamicBeams.beam");
		}
		BeamEndpoint at = BeamEndpoint.at(entity, anchor);
		return start(level, content, declared, at, at, durationTicks);
	}

	public static int trail(ServerLevel level, String content, String style, Entity entity, BeamEndpoint.Anchor anchor,
			int durationTicks) {
		return trail(level, definition(content), style, entity, anchor, durationTicks);
	}

	/** Ends a beam or trail early on every client; unknown or finished handles are ignored. */
	public static synchronized void stop(ServerLevel level, int handle) {
		Map<Integer, Active> active = ACTIVE.get(level);
		Active removed = active == null ? null : active.remove(handle);
		if (removed == null) return;
		RenderFxPayload stop = RenderFxPayload.stop(handle);
		for (ServerPlayer player : level.players()) {
			ServerPlayNetworking.send(player, stop); // also players who left range and may still draw it
		}
	}

	/** Ends every beam and trail with {@code entity} as an endpoint. */
	public static synchronized void stopAll(ServerLevel level, Entity entity) {
		Map<Integer, Active> active = ACTIVE.get(level);
		if (active == null) return;
		for (Integer handle : active.entrySet().stream()
				.filter(entry -> entry.getValue().follows(entity.getId())).map(Map.Entry::getKey).toList()) {
			stop(level, handle);
		}
	}

	/** Beams and trails running in {@code level}. */
	public static synchronized int activeCount(ServerLevel level) {
		Map<Integer, Active> active = ACTIVE.get(level);
		return active == null ? 0 : active.size();
	}

	private static int start(ServerLevel level, DynamicContentDefinition content, DynamicBeamStyle style,
			BeamEndpoint from, BeamEndpoint to, int durationTicks) {
		if (level == null) throw new IllegalArgumentException("Level is required");
		if (from == null || to == null) throw new IllegalArgumentException("Beam endpoints are required");
		int duration = durationTicks < 0 ? style.durationTicks() : durationTicks;
		if (duration > DynamicBeamStyle.MAX_DURATION_TICKS) {
			throw new IllegalArgumentException("Beam duration must be 0-" + DynamicBeamStyle.MAX_DURATION_TICKS + " ticks");
		}
		Map<Integer, Active> active = ACTIVE.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
		if (active.size() >= MAX_ACTIVE_PER_LEVEL) {
			// Oldest first: a runaway emitter replaces its own beams instead of starving everything else.
			Integer oldest = active.keySet().iterator().next();
			stop(level, oldest);
		}
		int handle = nextHandle++;
		if (nextHandle == Integer.MAX_VALUE) nextHandle = 1;
		RenderFxPayload payload = new RenderFxPayload(true, handle, content.name(), style.id(), from, to, duration, 0,
				ThreadLocalRandom.current().nextInt());
		Active beam = new Active(payload, level.getGameTime(), duration);
		active.put(handle, beam);
		send(level, beam);
		return handle;
	}

	private static void tick(ServerLevel level) {
		Map<Integer, Active> active;
		synchronized (DynamicBeams.class) {
			active = ACTIVE.get(level);
			if (active == null || active.isEmpty() || level.getGameTime() % 10 != 0) return;
			long now = level.getGameTime();
			Iterator<Map.Entry<Integer, Active>> iterator = active.entrySet().iterator();
			while (iterator.hasNext()) {
				Active beam = iterator.next().getValue();
				boolean expired = beam.duration > 0 && now - beam.started >= beam.duration;
				boolean orphaned = beam.lostEndpoint(level) || DynamicContentCatalog.find(beam.payload.content()) == null;
				if (expired || orphaned) {
					iterator.remove();
					if (orphaned && !expired) {
						RenderFxPayload stop = RenderFxPayload.stop(beam.payload.handle());
						for (ServerPlayer player : level.players()) {
							ServerPlayNetworking.send(player, stop);
						}
					}
					continue;
				}
				send(level, beam);
			}
		}
	}

	/**
	 * Sends to every player in range who has not seen it yet. Players are keyed by entity id, which changes when they
	 * rejoin, respawn or change dimension (when their client drops its beams), and are forgotten once well out of
	 * range, so a returning player is sent the beam again.
	 */
	private static void send(ServerLevel level, Active beam) {
		Vec3 a = beam.payload.from().resolve(level, 1.0F);
		Vec3 b = beam.payload.to().resolve(level, 1.0F);
		if (a == null && b == null) return;
		int age = (int) Math.max(0, level.getGameTime() - beam.started);
		double range = RANGE * RANGE;
		double forget = (RANGE + 16) * (RANGE + 16);
		Set<Integer> present = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			double distance = Math.min(a == null ? Double.MAX_VALUE : player.distanceToSqr(a),
					b == null ? Double.MAX_VALUE : player.distanceToSqr(b));
			if (beam.sentTo.contains(player.getId())) {
				if (distance <= forget) present.add(player.getId());
				continue;
			}
			if (distance > range) continue;
			ServerPlayNetworking.send(player, age == 0 ? beam.payload : beam.payload.aged(age));
			present.add(player.getId());
		}
		beam.sentTo.retainAll(present);
		beam.sentTo.addAll(present);
	}

	private static DynamicBeamStyle style(DynamicContentDefinition content, String style) {
		if (content == null) throw new IllegalArgumentException("Content definition is required");
		DynamicBeamStyle declared = content.renderFx().beam(style);
		if (declared == null) {
			String key = content.name() + ":" + style;
			if (warned.add(key)) LittleChemistry.LOGGER.warn("Generated behavior used undeclared beam style {}", key);
			throw new IllegalArgumentException("Content '" + content.name() + "' declares no beam style '" + style
					+ "'; declared: " + content.renderFx().beams().stream().map(DynamicBeamStyle::id).toList());
		}
		return declared;
	}

	private static DynamicContentDefinition definition(String name) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(name);
		if (definition == null) throw new IllegalArgumentException("No generated content named " + name);
		return definition;
	}

	private static final class Active {
		final RenderFxPayload payload;
		final long started;
		final int duration;
		final Set<Integer> sentTo = new HashSet<>();

		Active(RenderFxPayload payload, long started, int duration) {
			this.payload = payload;
			this.started = started;
			this.duration = duration;
		}

		boolean follows(int entity) {
			return payload.from().type() == BeamEndpoint.Type.ENTITY && payload.from().entity() == entity
					|| payload.to().type() == BeamEndpoint.Type.ENTITY && payload.to().entity() == entity;
		}

		boolean lostEndpoint(ServerLevel level) {
			return payload.from().resolve(level, 1.0F) == null || payload.to().resolve(level, 1.0F) == null;
		}
	}
}
