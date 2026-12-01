package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A remote client's failure report for generated content, so the server can repair it. */
public record LiveFailurePayload(String name, String report) implements CustomPacketPayload {
	public static final int MAX_REPORT = 16_000;
	public static final Type<LiveFailurePayload> TYPE = new Type<>(LittleChemistry.id("live_failure"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LiveFailurePayload> CODEC =
			CustomPacketPayload.codec(LiveFailurePayload::write, LiveFailurePayload::read);

	private static LiveFailurePayload read(RegistryFriendlyByteBuf buffer) {
		return new LiveFailurePayload(buffer.readUtf(128), buffer.readUtf(MAX_REPORT));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUtf(name, 128);
		buffer.writeUtf(report.length() > MAX_REPORT ? report.substring(0, MAX_REPORT) : report, MAX_REPORT);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
