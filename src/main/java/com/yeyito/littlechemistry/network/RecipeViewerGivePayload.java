package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** Recipe viewer cheat mode: asks the server to give the player a stack from the ingredient list. */
public record RecipeViewerGivePayload(ItemStack stack) implements CustomPacketPayload {
	public static final Type<RecipeViewerGivePayload> TYPE = new Type<>(LittleChemistry.id("recipe_viewer_give"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RecipeViewerGivePayload> CODEC =
			CustomPacketPayload.codec(RecipeViewerGivePayload::write, RecipeViewerGivePayload::read);

	private static RecipeViewerGivePayload read(RegistryFriendlyByteBuf buffer) {
		return new RecipeViewerGivePayload(ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.decode(buffer));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		ItemStack.OPTIONAL_UNTRUSTED_STREAM_CODEC.encode(buffer, stack);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
