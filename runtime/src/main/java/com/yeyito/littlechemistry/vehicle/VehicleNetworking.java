package com.yeyito.littlechemistry.vehicle;

import com.yeyito.littlechemistry.content.DynamicVehicleEntity;
import com.yeyito.littlechemistry.network.VehicleControlPayload;
import com.yeyito.littlechemistry.network.VehicleImpulsePayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Registers the vehicle payloads and accepts pilot controls on the server. */
public final class VehicleNetworking {
	private VehicleNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(VehicleControlPayload.TYPE, VehicleControlPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VehicleImpulsePayload.TYPE, VehicleImpulsePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(VehicleControlPayload.TYPE, (payload, context) -> {
			var player = context.player();
			if (player.level().getEntity(payload.vehicle()) instanceof DynamicVehicleEntity vehicle
					&& vehicle.getControllingPassenger() == player) {
				vehicle.acceptControls(payload.throttle(), payload.action1(), payload.action2());
			}
		});
	}
}
