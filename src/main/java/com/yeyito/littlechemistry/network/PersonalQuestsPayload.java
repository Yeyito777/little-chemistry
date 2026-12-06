package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * The definitions of the player's own quests (given at runtime, not in the catalog), sent before every
 * {@link QuestStatePayload}; {@code json} is a {@code PersonalQuest}. Clients without it still get the quest state and
 * simply do not list these quests.
 */
public record PersonalQuestsPayload(List<Entry> quests) implements CustomPacketPayload {
	public static final int MAX_QUESTS = 64;
	public static final int MAX_JSON = 8192;
	public static final Type<PersonalQuestsPayload> TYPE = new Type<>(LittleChemistry.id("personal_quests"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PersonalQuestsPayload> CODEC =
			CustomPacketPayload.codec(PersonalQuestsPayload::write, PersonalQuestsPayload::read);

	public record Entry(String key, String json) {
	}

	private static PersonalQuestsPayload read(RegistryFriendlyByteBuf buffer) {
		int size = Math.min(MAX_QUESTS, buffer.readVarInt());
		List<Entry> entries = new ArrayList<>(size);
		for (int index = 0; index < size; index++) entries.add(new Entry(buffer.readUtf(256), buffer.readUtf(MAX_JSON)));
		return new PersonalQuestsPayload(entries);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		List<Entry> sent = quests.stream().filter(entry -> entry.key().length() <= 256 && entry.json().length() <= MAX_JSON)
				.limit(MAX_QUESTS).toList();
		buffer.writeVarInt(sent.size());
		for (Entry entry : sent) {
			buffer.writeUtf(entry.key(), 256);
			buffer.writeUtf(entry.json(), MAX_JSON);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
