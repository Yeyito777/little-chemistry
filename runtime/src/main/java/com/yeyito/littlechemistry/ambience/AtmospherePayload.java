package com.yeyito.littlechemistry.ambience;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server-to-client atmosphere control: set a per-player value ({@code VALUE key v}), fire a stinger now
 * ({@code STINGER id}), play a transition of a dimension ({@code TRANSITION dimension id}), or clear all values.
 */
public record AtmospherePayload(int op, String first, String second, float value) implements CustomPacketPayload {
	public static final int VALUE = 0;
	public static final int STINGER = 1;
	public static final int TRANSITION = 2;
	public static final int CLEAR_VALUES = 3;
	public static final Type<AtmospherePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Atmospheres.NAMESPACE, "atmosphere"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AtmospherePayload> CODEC =
			CustomPacketPayload.codec(AtmospherePayload::write, AtmospherePayload::read);

	private static AtmospherePayload read(RegistryFriendlyByteBuf buffer) {
		return new AtmospherePayload(buffer.readByte(), buffer.readUtf(256), buffer.readUtf(256), buffer.readFloat());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByte(op);
		buffer.writeUtf(first, 256);
		buffer.writeUtf(second, 256);
		buffer.writeFloat(value);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
