package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client: the request state of the player's open menu {@code containerId}. */
public record CraftVerdictPayload(int containerId, JudgeView view) implements CustomPacketPayload {
	public static final Type<CraftVerdictPayload> TYPE = new Type<>(Engine.id("craft_verdict"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CraftVerdictPayload> CODEC =
			CustomPacketPayload.codec(CraftVerdictPayload::write, CraftVerdictPayload::read);

	private static CraftVerdictPayload read(RegistryFriendlyByteBuf buffer) {
		return new CraftVerdictPayload(buffer.readVarInt(), JudgeView.read(buffer));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(containerId);
		view.write(buffer);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
