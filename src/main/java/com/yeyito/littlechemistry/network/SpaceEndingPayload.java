package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.space.SpaceCredits;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Starts the ending on the client: the inventions to credit, whether this is a replay, and how many the world has. */
public record SpaceEndingPayload(List<SpaceCredits.Invention> inventions, boolean replay, int totalInventions)
		implements CustomPacketPayload {
	public static final Type<SpaceEndingPayload> TYPE = new Type<>(LittleChemistry.id("space_ending"));
	public static final StreamCodec<RegistryFriendlyByteBuf, SpaceEndingPayload> CODEC =
			CustomPacketPayload.codec(SpaceEndingPayload::write, SpaceEndingPayload::read);

	public SpaceEndingPayload {
		inventions = List.copyOf(inventions.subList(0, Math.min(inventions.size(), SpaceCredits.MAX_INVENTIONS)));
	}

	private static SpaceEndingPayload read(RegistryFriendlyByteBuf buffer) {
		int count = Math.min(buffer.readVarInt(), SpaceCredits.MAX_INVENTIONS);
		List<SpaceCredits.Invention> inventions = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			String name = buffer.readUtf(128);
			String inventor = buffer.readBoolean() ? buffer.readUtf(64) : null;
			inventions.add(new SpaceCredits.Invention(name, inventor));
		}
		boolean replay = buffer.readBoolean();
		return new SpaceEndingPayload(inventions, replay, buffer.readVarInt());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(inventions.size());
		for (SpaceCredits.Invention invention : inventions) {
			buffer.writeUtf(invention.name(), 128);
			buffer.writeBoolean(invention.inventor() != null);
			if (invention.inventor() != null) buffer.writeUtf(invention.inventor(), 64);
		}
		buffer.writeBoolean(replay);
		buffer.writeVarInt(totalInventions);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
