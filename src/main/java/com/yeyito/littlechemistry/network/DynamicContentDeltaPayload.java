package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.io.IOException;
import java.util.UUID;

/**
 * One catalog change, deflated: the definitions added or replaced and the names removed going from {@code baseRevision}
 * to {@code revision}. Only a client holding exactly {@code baseRevision} applies it; any other asks for a resync.
 * Sent only to clients that registered it; others keep receiving the whole catalog.
 */
public record DynamicContentDeltaPayload(UUID serverId, long baseRevision, long revision, byte[] deflated)
		implements CustomPacketPayload {
	public static final Type<DynamicContentDeltaPayload> TYPE = new Type<>(LittleChemistry.id("dynamic_content_delta_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DynamicContentDeltaPayload> CODEC =
			CustomPacketPayload.codec(DynamicContentDeltaPayload::write, DynamicContentDeltaPayload::read);

	public byte[] inflate() throws IOException {
		return CatalogCompression.inflate(deflated, DynamicContentDeflatedPayload.MAX_INFLATED_BYTES);
	}

	private static DynamicContentDeltaPayload read(RegistryFriendlyByteBuf buffer) {
		return new DynamicContentDeltaPayload(buffer.readUUID(), buffer.readVarLong(), buffer.readVarLong(),
				buffer.readByteArray(DynamicContentDeflatedPayload.MAX_DEFLATED_BYTES));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUUID(serverId);
		buffer.writeVarLong(baseRevision);
		buffer.writeVarLong(revision);
		buffer.writeByteArray(deflated);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
