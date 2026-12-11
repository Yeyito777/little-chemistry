package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client to server: what the player typed as their request for the open menu {@code containerId} (0: the inventory's
 * 2x2 grid). Sent on submit and right before Make Recipe; the next Make Recipe of that menu uses it. Blank: surprise.
 */
public record CraftRequestPayload(int containerId, String text) implements CustomPacketPayload {
	public static final Type<CraftRequestPayload> TYPE = new Type<>(Engine.id("craft_request"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CraftRequestPayload> CODEC =
			CustomPacketPayload.codec(CraftRequestPayload::write, CraftRequestPayload::read);
	private static final int WIRE_MAX = JudgeText.MAX_REQUEST * 4;

	private static CraftRequestPayload read(RegistryFriendlyByteBuf buffer) {
		return new CraftRequestPayload(buffer.readVarInt(), buffer.readUtf(WIRE_MAX));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(containerId);
		String clipped = text == null ? "" : text.length() <= WIRE_MAX ? text : text.substring(0, WIRE_MAX);
		buffer.writeUtf(clipped, WIRE_MAX);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
