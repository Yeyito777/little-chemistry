package com.yeyito.littlechemistry.gameplay.modifiers.wish;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: a wish typed at the Tinker's Bench at {@code pos}; the offering is what the player holds. */
public record BenchWishPayload(BlockPos pos, String text) implements CustomPacketPayload {
	public static final Type<BenchWishPayload> TYPE = new Type<>(LittleChemistry.id("bench_wish"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BenchWishPayload> CODEC =
			CustomPacketPayload.codec(BenchWishPayload::write, BenchWishPayload::read);
	private static final int WIRE_MAX = JudgeText.MAX_REQUEST * 4;

	private static BenchWishPayload read(RegistryFriendlyByteBuf buffer) {
		return new BenchWishPayload(buffer.readBlockPos(), buffer.readUtf(WIRE_MAX));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeBlockPos(pos);
		String clipped = text == null ? "" : text.length() <= WIRE_MAX ? text : text.substring(0, WIRE_MAX);
		buffer.writeUtf(clipped, WIRE_MAX);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
