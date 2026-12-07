package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A Little Chemistry ability key (slot 1-4) went down or up on the client. */
public record AbilityKeyPayload(int slot, boolean down) implements CustomPacketPayload {
	public static final Type<AbilityKeyPayload> TYPE = new Type<>(Engine.id("ability_key"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AbilityKeyPayload> CODEC =
			CustomPacketPayload.codec(AbilityKeyPayload::write, AbilityKeyPayload::read);

	private static AbilityKeyPayload read(RegistryFriendlyByteBuf buffer) {
		return new AbilityKeyPayload(buffer.readByte(), buffer.readBoolean());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByte(slot);
		buffer.writeBoolean(down);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
