package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The food values the client cannot see for itself: vanilla only sends saturation alongside health or hunger changes
 * and never sends exhaustion, and the natural regeneration game rule lives on the server.
 */
public record FoodStatsPayload(float saturation, float exhaustion, boolean naturalRegeneration)
		implements CustomPacketPayload {
	public static final Type<FoodStatsPayload> TYPE = new Type<>(LittleChemistry.id("food_stats"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FoodStatsPayload> CODEC =
			CustomPacketPayload.codec(FoodStatsPayload::write, FoodStatsPayload::read);

	private static FoodStatsPayload read(RegistryFriendlyByteBuf buffer) {
		return new FoodStatsPayload(buffer.readFloat(), buffer.readFloat(), buffer.readBoolean());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeFloat(saturation);
		buffer.writeFloat(exhaustion);
		buffer.writeBoolean(naturalRegeneration);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
