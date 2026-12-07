package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.dimension.DynamicDimensionSpec;
import com.yeyito.littlechemistry.dimension.RealmDefinitions;
import com.yeyito.littlechemistry.dimension.RealmTravelEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where a dimension's atmosphere comes from, and the server API that steers it per player.
 *
 * <p>Sources, first match wins: an atmosphere a host mod registered for a dimension id ({@link #register}, call it on
 * both sides during init), then the realm of the synchronized catalog whose level id is the dimension
 * ({@code DynamicDimensionSpec.atmosphere}). Everything else plays vanilla.</p>
 *
 * <p>Server API (generated behavior and host mods): {@link #setValue} feeds conditions and {@code gainValue} layers,
 * {@link #stinger} fires a stinger now, {@link #transition} plays a named transition. Realm travel plays the
 * destination's transitions by itself ({@link RealmTravelEvents#ARRIVED}).</p>
 */
public final class Atmospheres {
	/** The runtime's engine namespace (payload ids). */
	public static final String NAMESPACE = "little_chemistry";
	static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/ambience");
	private static final Map<Identifier, Registered> HOSTED = new ConcurrentHashMap<>();

	private Atmospheres() {
	}

	/** An atmosphere and the content whose own sounds its short sound ids name (null: only qualified references). */
	public record Resolved(DynamicAtmosphere atmosphere, @Nullable String owner, @Nullable DynamicDimensionSpec realm) {
	}

	private record Registered(DynamicAtmosphere atmosphere, @Nullable String owner) {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(AtmospherePayload.TYPE, AtmospherePayload.CODEC);
		AtmosphereCommands.register();
		RealmTravelEvents.ARRIVED.register((player, from, to, effect) -> {
			Resolved resolved = forDimension(to);
			if (resolved == null) return;
			String id = resolved.atmosphere().transition(effect) != null ? effect : resolved.atmosphere().entry();
			if (id == null) return;
			send(player, new AtmospherePayload(AtmospherePayload.TRANSITION, to.identifier().toString(), id, 0));
		});
	}

	/**
	 * Gives a dimension (any mod's) an atmosphere on this side. Host mods call it in common init so both the server
	 * (for listings) and every client have it. {@code ownerContent} names the content whose sounds short ids refer to,
	 * or null.
	 */
	public static void register(Identifier dimension, DynamicAtmosphere atmosphere, @Nullable String ownerContent) {
		HOSTED.put(dimension, new Registered(atmosphere, ownerContent));
	}

	public static void register(Identifier dimension, DynamicAtmosphere atmosphere) {
		register(dimension, atmosphere, null);
	}

	public static void unregister(Identifier dimension) {
		HOSTED.remove(dimension);
	}

	/** The atmosphere of a dimension, or null for vanilla. */
	public static @Nullable Resolved forDimension(ResourceKey<Level> dimension) {
		Registered hosted = HOSTED.get(dimension.identifier());
		if (hosted != null) return hosted.atmosphere().isNone() ? null : new Resolved(hosted.atmosphere(), hosted.owner(), null);
		String name = RealmDefinitions.contentName(dimension);
		if (name == null) return null;
		DynamicContentDefinition definition = DynamicContentCatalog.find(name);
		DynamicDimensionSpec spec = definition == null ? null : definition.dimension();
		if (spec == null || spec.atmosphere().isNone()) return null;
		return new Resolved(spec.atmosphere(), definition.name(), spec);
	}

	/** Every dimension id with a host-registered atmosphere. */
	public static List<Identifier> hosted() {
		return List.copyOf(HOSTED.keySet());
	}

	/**
	 * Sets a per-player value that atmosphere conditions ({@code AmbienceCondition.value}) and layers
	 * ({@code scaledBy}) read, e.g. a fear meter or "in the generator room". Values live for the session only.
	 */
	public static void setValue(ServerPlayer player, String key, float value) {
		send(player, new AtmospherePayload(AtmospherePayload.VALUE, key, "", value));
	}

	public static void clearValues(ServerPlayer player) {
		send(player, new AtmospherePayload(AtmospherePayload.CLEAR_VALUES, "", "", 0));
	}

	/** Fires stinger {@code id} of the player's current dimension now (ignores its timer and condition). */
	public static void stinger(ServerPlayer player, String id) {
		send(player, new AtmospherePayload(AtmospherePayload.STINGER, id, "", 0));
	}

	/** Plays transition {@code id} of the player's current dimension's atmosphere (null: its entry transition). */
	public static void transition(ServerPlayer player, @Nullable String id) {
		send(player, new AtmospherePayload(AtmospherePayload.TRANSITION, player.level().dimension().identifier().toString(),
				id == null ? "" : id, 0));
	}

	private static void send(ServerPlayer player, AtmospherePayload payload) {
		if (ServerPlayNetworking.canSend(player, AtmospherePayload.TYPE)) ServerPlayNetworking.send(player, payload);
		else LOGGER.debug("Atmosphere payload not sent to {}: no channel", player.getName().getString());
	}
}
