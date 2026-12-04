package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Pilot controls vanilla does not send: the two vehicle action keys and the plane throttle the pilot's client owns.
 * Movement keys already reach the server through vanilla's player input packet.
 */
public record VehicleControlPayload(int vehicle, float throttle, boolean action1, boolean action2)
		implements CustomPacketPayload {
	public static final Type<VehicleControlPayload> TYPE = new Type<>(LittleChemistry.id("vehicle_control"));
	public static final StreamCodec<RegistryFriendlyByteBuf, VehicleControlPayload> CODEC =
			CustomPacketPayload.codec(VehicleControlPayload::write, VehicleControlPayload::read);

	private static VehicleControlPayload read(RegistryFriendlyByteBuf buffer) {
		int vehicle = buffer.readVarInt();
		float throttle = buffer.readFloat();
		byte actions = buffer.readByte();
		return new VehicleControlPayload(vehicle, throttle, (actions & 1) != 0, (actions & 2) != 0);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(vehicle);
		buffer.writeFloat(throttle);
		buffer.writeByte((action1 ? 1 : 0) | (action2 ? 2 : 0));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
