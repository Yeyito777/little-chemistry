package com.yeyito.littlechemistry.dimension;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Server-side realm travel events (fired on the server thread after the traveller has been placed). */
public final class RealmTravelEvents {
	/**
	 * A player arrived somewhere through realm travel (portal, realm link, behavior/API call, respawn into a realm).
	 * {@code effect} is the free name an exit's arrival declares (e.g. an atmosphere transition), or null for the
	 * destination's default.
	 */
	public static final Event<Arrived> ARRIVED = EventFactory.createArrayBacked(Arrived.class,
			listeners -> (player, from, to, effect) -> {
				for (Arrived listener : listeners) listener.arrived(player, from, to, effect);
			});

	private RealmTravelEvents() {
	}

	@FunctionalInterface
	public interface Arrived {
		void arrived(ServerPlayer player, ResourceKey<Level> from, ResourceKey<Level> to, @Nullable String effect);
	}
}
