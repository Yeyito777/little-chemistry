package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** A player's quest log (started and completed quests with objective counts); {@code open} opens the log screen. */
public record QuestStatePayload(List<Entry> quests, boolean open, String focus) implements CustomPacketPayload {
	public static final Type<QuestStatePayload> TYPE = new Type<>(LittleChemistry.id("quest_state"));
	public static final StreamCodec<RegistryFriendlyByteBuf, QuestStatePayload> CODEC =
			CustomPacketPayload.codec(QuestStatePayload::write, QuestStatePayload::read);

	public record Entry(String key, boolean complete, int[] counts) {
	}

	private static QuestStatePayload read(RegistryFriendlyByteBuf buffer) {
		int size = buffer.readVarInt();
		List<Entry> entries = new ArrayList<>();
		for (int i = 0; i < size && i < 4096; i++) {
			String key = buffer.readUtf(256);
			boolean complete = buffer.readBoolean();
			int[] counts = new int[Math.min(16, buffer.readVarInt())];
			for (int j = 0; j < counts.length; j++) counts[j] = buffer.readVarInt();
			entries.add(new Entry(key, complete, counts));
		}
		return new QuestStatePayload(entries, buffer.readBoolean(), buffer.readUtf(256));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(quests.size());
		for (Entry entry : quests) {
			buffer.writeUtf(entry.key(), 256);
			buffer.writeBoolean(entry.complete());
			buffer.writeVarInt(Math.min(16, entry.counts().length));
			for (int j = 0; j < Math.min(16, entry.counts().length); j++) buffer.writeVarInt(entry.counts()[j]);
		}
		buffer.writeBoolean(open);
		buffer.writeUtf(focus, 256);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
