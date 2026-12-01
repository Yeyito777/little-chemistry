package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A live feature's own message between its client and server halves, in either direction. */
public record LiveMessagePayload(String feature, String channel, CompoundTag message) implements CustomPacketPayload {
	public static final int MAX_BYTES = 1024 * 1024;
	public static final Type<LiveMessagePayload> TYPE = new Type<>(LittleChemistry.id("live_message"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LiveMessagePayload> CODEC =
			CustomPacketPayload.codec(LiveMessagePayload::write, LiveMessagePayload::read);

	private static LiveMessagePayload read(RegistryFriendlyByteBuf buffer) {
		String feature = buffer.readUtf(128);
		String channel = buffer.readUtf(256);
		CompoundTag message = buffer.readNbt();
		return new LiveMessagePayload(feature, channel, message == null ? new CompoundTag() : message);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUtf(feature, 128);
		buffer.writeUtf(channel, 256);
		buffer.writeNbt(message);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
