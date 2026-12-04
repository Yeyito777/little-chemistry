package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A remote client's failure report for generated content, so the server can repair it. {@code sourceHash} names the
 * behavior version the client was running ({@code DynamicBehaviorSource.sourceHash}); empty from older clients.
 */
public record LiveFailurePayload(String name, String report, String sourceHash) implements CustomPacketPayload {
	public static final int MAX_REPORT = 16_000;
	public static final Type<LiveFailurePayload> TYPE = new Type<>(LittleChemistry.id("live_failure"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LiveFailurePayload> CODEC =
			CustomPacketPayload.codec(LiveFailurePayload::write, LiveFailurePayload::read);

	private static LiveFailurePayload read(RegistryFriendlyByteBuf buffer) {
		String name = buffer.readUtf(128);
		String report = buffer.readUtf(MAX_REPORT);
		// Trailing and optional, so a report from a client without hashes still decodes.
		String hash = buffer.isReadable() ? buffer.readUtf(64) : "";
		return new LiveFailurePayload(name, report, hash);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUtf(name, 128);
		buffer.writeUtf(report.length() > MAX_REPORT ? report.substring(0, MAX_REPORT) : report, MAX_REPORT);
		buffer.writeUtf(sourceHash == null ? "" : sourceHash, 64);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
