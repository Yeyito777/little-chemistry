package com.yeyito.littlechemistry.screen;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** What a client needs to build a generated screen's menu: whose screen, which one, its host, and the host's slots. */
public record ScreenOpenData(String content, String screen, int hostKind, long locator, int containerSize) {
	public static final StreamCodec<RegistryFriendlyByteBuf, ScreenOpenData> STREAM_CODEC = StreamCodec.of(
			(buffer, value) -> {
				buffer.writeUtf(value.content, 64);
				buffer.writeUtf(value.screen, 32);
				buffer.writeVarInt(value.hostKind);
				buffer.writeLong(value.locator);
				buffer.writeVarInt(value.containerSize);
			},
			buffer -> new ScreenOpenData(buffer.readUtf(64), buffer.readUtf(32), buffer.readVarInt(), buffer.readLong(),
					Math.max(0, Math.min(256, buffer.readVarInt()))));
}
