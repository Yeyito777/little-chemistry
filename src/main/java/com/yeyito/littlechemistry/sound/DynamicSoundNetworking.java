package com.yeyito.littlechemistry.sound;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/** Common registration for content sounds: the loop channel and the server loop tracker. */
public final class DynamicSoundNetworking {
	private DynamicSoundNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(DynamicSoundLoopPayload.TYPE, DynamicSoundLoopPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(DynamicSoundLoops::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DynamicSoundLoops.clear());
	}
}
