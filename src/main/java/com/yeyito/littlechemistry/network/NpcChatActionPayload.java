package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client to server, for NPC chat: {@link #OPEN} the NPC with {@code entityId} (the Talk key), {@link #SAY}
 * {@code text}, {@link #TRADE} accept the offer {@code text}, or {@link #CLOSE} the conversation. The server checks
 * everything against the player's own open conversation.
 */
public record NpcChatActionPayload(int kind, int entityId, String text) implements CustomPacketPayload {
	public static final int OPEN = 0;
	public static final int SAY = 1;
	public static final int TRADE = 2;
	public static final int CLOSE = 3;
	public static final int MAX_TEXT = 500;
	public static final Type<NpcChatActionPayload> TYPE = new Type<>(LittleChemistry.id("npc_chat_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, NpcChatActionPayload> CODEC =
			CustomPacketPayload.codec(NpcChatActionPayload::write, NpcChatActionPayload::read);

	private static NpcChatActionPayload read(RegistryFriendlyByteBuf buffer) {
		return new NpcChatActionPayload(buffer.readByte(), buffer.readVarInt(), buffer.readUtf(MAX_TEXT));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByte(kind);
		buffer.writeVarInt(entityId);
		buffer.writeUtf(text == null ? "" : text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT), MAX_TEXT);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
