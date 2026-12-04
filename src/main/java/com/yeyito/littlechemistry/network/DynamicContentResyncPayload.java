package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * A client that received a delta it cannot apply reports the catalog it holds; the server answers with the missing
 * deltas when it still has them, otherwise with the whole catalog. {@code revision} is -1 when the client holds none.
 */
public record DynamicContentResyncPayload(UUID serverId, long revision) implements CustomPacketPayload {
	public static final UUID NONE = new UUID(0, 0);
	public static final Type<DynamicContentResyncPayload> TYPE = new Type<>(LittleChemistry.id("dynamic_content_resync"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DynamicContentResyncPayload> CODEC =
			CustomPacketPayload.codec(DynamicContentResyncPayload::write, DynamicContentResyncPayload::read);

	private static DynamicContentResyncPayload read(RegistryFriendlyByteBuf buffer) {
		return new DynamicContentResyncPayload(buffer.readUUID(), buffer.readVarLong());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUUID(serverId);
		buffer.writeVarLong(revision);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
