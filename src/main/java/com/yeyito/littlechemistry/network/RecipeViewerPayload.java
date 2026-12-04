package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A deflated {@link com.yeyito.littlechemistry.viewer.ViewerSnapshot} for the client recipe viewer. */
public record RecipeViewerPayload(long revision, byte[] snapshot) implements CustomPacketPayload {
	public static final int MAX_SNAPSHOT_BYTES = Integer.MAX_VALUE;
	public static final Type<RecipeViewerPayload> TYPE = new Type<>(LittleChemistry.id("recipe_viewer_v1"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RecipeViewerPayload> CODEC =
			CustomPacketPayload.codec(RecipeViewerPayload::write, RecipeViewerPayload::read);

	private static RecipeViewerPayload read(RegistryFriendlyByteBuf buffer) {
		return new RecipeViewerPayload(buffer.readVarLong(), buffer.readByteArray(MAX_SNAPSHOT_BYTES));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarLong(revision);
		buffer.writeByteArray(snapshot);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
