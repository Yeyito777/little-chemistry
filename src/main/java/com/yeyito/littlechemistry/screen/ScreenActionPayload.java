package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A player acting on widget {@code widget} of their open generated screen (the server validates everything). */
public record ScreenActionPayload(int containerId, int widget, double number, String text) implements CustomPacketPayload {
	public static final Type<ScreenActionPayload> TYPE = new Type<>(LittleChemistry.id("screen_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ScreenActionPayload> CODEC =
			CustomPacketPayload.codec(ScreenActionPayload::write, ScreenActionPayload::read);

	private static ScreenActionPayload read(RegistryFriendlyByteBuf buffer) {
		return new ScreenActionPayload(buffer.readVarInt(), buffer.readVarInt(), buffer.readDouble(), buffer.readUtf(512));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(containerId);
		buffer.writeVarInt(widget);
		buffer.writeDouble(number);
		buffer.writeUtf(text == null ? "" : text.length() > 512 ? text.substring(0, 512) : text, 512);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
