package com.yeyito.littlechemistry.network;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Every local time field on the server ({@code com.yeyito.littlechemistry.live.LocalTime}), sent after a change. */
public record LocalTimePayload(List<Entry> entries) implements CustomPacketPayload {
	public static final int MAX_BYTES = 1 << 20;
	private static final int MAX_EXEMPT = 1024;
	public static final Type<LocalTimePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("little_chemistry", "local_time"));
	public static final StreamCodec<RegistryFriendlyByteBuf, LocalTimePayload> CODEC =
			CustomPacketPayload.codec(LocalTimePayload::write, LocalTimePayload::read);

	public record Entry(int id, Identifier dimension, int mode, double minX, double minY, double minZ, double maxX,
			double maxY, double maxZ, double radius, int anchor, @Nullable UUID target, float rate, int affects,
			boolean players, List<UUID> exempt) {
	}

	private static LocalTimePayload read(RegistryFriendlyByteBuf buffer) {
		int count = buffer.readVarInt();
		if (count < 0 || count > 4096) throw new IllegalArgumentException("Too many time fields: " + count);
		List<Entry> entries = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			int id = buffer.readVarInt();
			Identifier dimension = buffer.readIdentifier();
			int mode = buffer.readVarInt();
			double minX = buffer.readDouble(), minY = buffer.readDouble(), minZ = buffer.readDouble();
			double maxX = buffer.readDouble(), maxY = buffer.readDouble(), maxZ = buffer.readDouble();
			double radius = buffer.readDouble();
			int anchor = buffer.readVarInt();
			UUID target = buffer.readBoolean() ? UUIDUtil.STREAM_CODEC.decode(buffer) : null;
			float rate = buffer.readFloat();
			int affects = buffer.readVarInt();
			boolean players = buffer.readBoolean();
			int exemptCount = buffer.readVarInt();
			if (exemptCount < 0 || exemptCount > MAX_EXEMPT) throw new IllegalArgumentException("Too many exemptions");
			List<UUID> exempt = new ArrayList<>(exemptCount);
			for (int j = 0; j < exemptCount; j++) exempt.add(UUIDUtil.STREAM_CODEC.decode(buffer));
			entries.add(new Entry(id, dimension, mode, minX, minY, minZ, maxX, maxY, maxZ, radius, anchor, target, rate,
					affects, players, exempt));
		}
		return new LocalTimePayload(entries);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(entries.size());
		for (Entry entry : entries) {
			buffer.writeVarInt(entry.id);
			buffer.writeIdentifier(entry.dimension);
			buffer.writeVarInt(entry.mode);
			buffer.writeDouble(entry.minX);
			buffer.writeDouble(entry.minY);
			buffer.writeDouble(entry.minZ);
			buffer.writeDouble(entry.maxX);
			buffer.writeDouble(entry.maxY);
			buffer.writeDouble(entry.maxZ);
			buffer.writeDouble(entry.radius);
			buffer.writeVarInt(entry.anchor);
			buffer.writeBoolean(entry.target != null);
			if (entry.target != null) UUIDUtil.STREAM_CODEC.encode(buffer, entry.target);
			buffer.writeFloat(entry.rate);
			buffer.writeVarInt(entry.affects);
			buffer.writeBoolean(entry.players);
			List<UUID> exempt = entry.exempt.size() > MAX_EXEMPT ? entry.exempt.subList(0, MAX_EXEMPT) : entry.exempt;
			buffer.writeVarInt(exempt.size());
			for (UUID uuid : exempt) UUIDUtil.STREAM_CODEC.encode(buffer, uuid);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
