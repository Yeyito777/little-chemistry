package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: the whole state of the player's conversation with one NPC (small: a bounded history), sent when it
 * opens and after every change. {@code closed} ends it; {@code note} says why.
 */
public record NpcChatPayload(int entityId, String name, String role, List<Line> lines, boolean typing,
		List<Offer> offers, boolean closed, String note) implements CustomPacketPayload {
	public static final int MAX_LINES = 60;
	public static final Type<NpcChatPayload> TYPE = new Type<>(LittleChemistry.id("npc_chat"));
	public static final StreamCodec<RegistryFriendlyByteBuf, NpcChatPayload> CODEC =
			CustomPacketPayload.codec(NpcChatPayload::write, NpcChatPayload::read);

	/** {@code speaker}: 0 the NPC, 1 the player, 2 the game (gifts, trades, limits). */
	public record Line(int speaker, String text) {
		public static final int NPC = 0;
		public static final int PLAYER = 1;
		public static final int GAME = 2;
	}

	public record Offer(String id, List<ItemStack> wants, List<ItemStack> gives, boolean affordable) {
	}

	private static NpcChatPayload read(RegistryFriendlyByteBuf buffer) {
		int entityId = buffer.readVarInt();
		String name = buffer.readUtf(64);
		String role = buffer.readUtf(128);
		int lineCount = Math.min(MAX_LINES, buffer.readVarInt());
		List<Line> lines = new ArrayList<>(lineCount);
		for (int index = 0; index < lineCount; index++) lines.add(new Line(buffer.readByte(), buffer.readUtf(1024)));
		boolean typing = buffer.readBoolean();
		int offerCount = Math.min(16, buffer.readVarInt());
		List<Offer> offers = new ArrayList<>(offerCount);
		for (int index = 0; index < offerCount; index++) {
			String id = buffer.readUtf(32);
			List<ItemStack> wants = stacks(buffer);
			List<ItemStack> gives = stacks(buffer);
			offers.add(new Offer(id, wants, gives, buffer.readBoolean()));
		}
		boolean closed = buffer.readBoolean();
		String note = buffer.readUtf(256);
		return new NpcChatPayload(entityId, name, role, lines, typing, offers, closed, note);
	}

	private static List<ItemStack> stacks(RegistryFriendlyByteBuf buffer) {
		int count = Math.min(4, buffer.readVarInt());
		List<ItemStack> stacks = new ArrayList<>(count);
		for (int index = 0; index < count; index++) stacks.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer));
		return stacks;
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(entityId);
		buffer.writeUtf(name, 64);
		buffer.writeUtf(role, 128);
		List<Line> sent = lines.size() <= MAX_LINES ? lines : lines.subList(lines.size() - MAX_LINES, lines.size());
		buffer.writeVarInt(sent.size());
		for (Line line : sent) {
			buffer.writeByte(line.speaker());
			buffer.writeUtf(line.text().length() <= 1024 ? line.text() : line.text().substring(0, 1024), 1024);
		}
		buffer.writeBoolean(typing);
		List<Offer> sentOffers = offers.size() <= 16 ? offers : offers.subList(0, 16);
		buffer.writeVarInt(sentOffers.size());
		for (Offer offer : sentOffers) {
			buffer.writeUtf(offer.id(), 32);
			writeStacks(buffer, offer.wants());
			writeStacks(buffer, offer.gives());
			buffer.writeBoolean(offer.affordable());
		}
		buffer.writeBoolean(closed);
		buffer.writeUtf(note == null ? "" : note.length() <= 256 ? note : note.substring(0, 256), 256);
	}

	private static void writeStacks(RegistryFriendlyByteBuf buffer, List<ItemStack> stacks) {
		List<ItemStack> sent = stacks.size() <= 4 ? stacks : stacks.subList(0, 4);
		buffer.writeVarInt(sent.size());
		for (ItemStack stack : sent) ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
