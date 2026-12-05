package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Starts (or stops) one of a generated definition's screen effect presets on the receiving client. The client looks
 * the preset up in its synchronized catalog, so only names travel.
 */
public record ScreenFxPayload(String content, String effect, float intensity, boolean stop)
		implements CustomPacketPayload {
	public static final Type<ScreenFxPayload> TYPE = new Type<>(LittleChemistry.id("screen_fx"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ScreenFxPayload> CODEC =
			CustomPacketPayload.codec(ScreenFxPayload::write, ScreenFxPayload::read);

	private static ScreenFxPayload read(RegistryFriendlyByteBuf buffer) {
		return new ScreenFxPayload(buffer.readUtf(64), buffer.readUtf(32), buffer.readFloat(), buffer.readBoolean());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUtf(content, 64);
		buffer.writeUtf(effect, 32);
		buffer.writeFloat(intensity);
		buffer.writeBoolean(stop);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
