package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Asks the server to sort the storage section that contains {@code slot} of the open container. */
public record SortInventoryPayload(int containerId, int slot) implements CustomPacketPayload {
	public static final Type<SortInventoryPayload> TYPE = new Type<>(LittleChemistry.id("sort_inventory"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SortInventoryPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SortInventoryPayload::containerId,
			ByteBufCodecs.VAR_INT, SortInventoryPayload::slot,
			SortInventoryPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
