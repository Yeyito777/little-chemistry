package com.yeyito.littlechemistry.client.space;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.network.SpaceEndingPayload;
import com.yeyito.littlechemistry.network.SpacePlanetPayload;
import com.yeyito.littlechemistry.space.PlanetMapData;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.io.IOException;

/** Client side of space: the planet map, the ending, and their lifecycles. */
public final class SpaceClient {
	private SpaceClient() {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(SpacePlanetPayload.TYPE, (payload, context) -> {
			try {
				PlanetTexture.accept(PlanetMapData.decode(payload.mapBytes()));
			} catch (IOException invalid) {
				LittleChemistry.LOGGER.warn("Ignoring an invalid planet map from the server", invalid);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(SpaceEndingPayload.TYPE,
				(payload, context) -> SpaceEnding.start(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(SpaceEnding::tick);
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			SpaceEnding.stop(client);
			PlanetTexture.clearWorld();
		});
	}
}
