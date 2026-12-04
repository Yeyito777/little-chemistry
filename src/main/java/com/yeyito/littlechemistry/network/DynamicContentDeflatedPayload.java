package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.io.IOException;
import java.util.UUID;

/**
 * The catalog snapshot deflated (about 4x smaller: most of it is behavior source). Sent to clients that registered
 * it; older clients still receive the plain {@link DynamicContentPayload} while the catalog fits its 8 MiB limit.
 */
public record DynamicContentDeflatedPayload(UUID serverId, long revision, byte[] deflated)
		implements CustomPacketPayload {
	/** No size cap on the catalog: the only bound left is what a Java byte array can hold. */
	public static final int MAX_DEFLATED_BYTES = Integer.MAX_VALUE;
	public static final int MAX_INFLATED_BYTES = Integer.MAX_VALUE;
	public static final Type<DynamicContentDeflatedPayload> TYPE = new Type<>(LittleChemistry.id("dynamic_content_v9"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DynamicContentDeflatedPayload> CODEC =
			CustomPacketPayload.codec(DynamicContentDeflatedPayload::write, DynamicContentDeflatedPayload::read);

	public static DynamicContentDeflatedPayload of(DynamicContentPayload payload) {
		return new DynamicContentDeflatedPayload(payload.serverId(), payload.revision(),
				CatalogCompression.deflate(payload.definitionsJson()));
	}

	public DynamicContentPayload inflate() throws IOException {
		return new DynamicContentPayload(serverId, revision, CatalogCompression.inflate(deflated, MAX_INFLATED_BYTES));
	}

	private static DynamicContentDeflatedPayload read(RegistryFriendlyByteBuf buffer) {
		return new DynamicContentDeflatedPayload(buffer.readUUID(), buffer.readVarLong(),
				buffer.readByteArray(MAX_DEFLATED_BYTES));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUUID(serverId);
		buffer.writeVarLong(revision);
		buffer.writeByteArray(deflated);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
