package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A velocity change the server applies to a vehicle whose pilot's client owns its movement. */
public record VehicleImpulsePayload(int vehicle, double x, double y, double z) implements CustomPacketPayload {
	public static final Type<VehicleImpulsePayload> TYPE = new Type<>(LittleChemistry.id("vehicle_impulse"));
	public static final StreamCodec<RegistryFriendlyByteBuf, VehicleImpulsePayload> CODEC =
			CustomPacketPayload.codec(VehicleImpulsePayload::write, VehicleImpulsePayload::read);

	private static VehicleImpulsePayload read(RegistryFriendlyByteBuf buffer) {
		return new VehicleImpulsePayload(buffer.readVarInt(), buffer.readDouble(), buffer.readDouble(),
				buffer.readDouble());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(vehicle);
		buffer.writeDouble(x);
		buffer.writeDouble(y);
		buffer.writeDouble(z);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
