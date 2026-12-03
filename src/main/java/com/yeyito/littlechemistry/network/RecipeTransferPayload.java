package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Recipe viewer transfer button: asks the server to move one craft (or, with {@code max}, as many as fit) of a viewer
 * recipe from the player's inventory into the open station. Only IDs travel; the server resolves the recipe from its
 * own snapshot of the given revision.
 */
public record RecipeTransferPayload(int containerId, long revision, String recipeId, boolean max)
		implements CustomPacketPayload {
	public static final int MAX_RECIPE_ID_LENGTH = 1024;
	public static final Type<RecipeTransferPayload> TYPE = new Type<>(LittleChemistry.id("recipe_transfer"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RecipeTransferPayload> CODEC =
			CustomPacketPayload.codec(RecipeTransferPayload::write, RecipeTransferPayload::read);

	private static RecipeTransferPayload read(RegistryFriendlyByteBuf buffer) {
		return new RecipeTransferPayload(buffer.readVarInt(), buffer.readLong(), buffer.readUtf(MAX_RECIPE_ID_LENGTH),
				buffer.readBoolean());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(containerId);
		buffer.writeLong(revision);
		buffer.writeUtf(recipeId, MAX_RECIPE_ID_LENGTH);
		buffer.writeBoolean(max);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
