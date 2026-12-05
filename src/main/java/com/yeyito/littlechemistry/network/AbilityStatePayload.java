package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The whole ability state of the receiving player: meters (with ticks until regeneration resumes), cooldowns, grants
 * (-1 remaining = permanent), HUD values, texts, and timers. Times are ticks remaining. Small: tens of entries.
 */
public record AbilityStatePayload(List<Meter> meters, List<Timed> cooldowns, List<Timed> grants,
		Map<String, Double> values, Map<String, String> texts, List<Timed> timers) implements CustomPacketPayload {
	public static final Type<AbilityStatePayload> TYPE = new Type<>(LittleChemistry.id("ability_state"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AbilityStatePayload> CODEC =
			CustomPacketPayload.codec(AbilityStatePayload::write, AbilityStatePayload::read);
	private static final int MAX_ENTRIES = 4096;

	public record Meter(String key, double value, int pause) {
	}

	public record Timed(String key, int remaining, int total) {
	}

	private static AbilityStatePayload read(RegistryFriendlyByteBuf buffer) {
		List<Meter> meters = new ArrayList<>();
		for (int i = 0, n = count(buffer); i < n; i++) {
			meters.add(new Meter(buffer.readUtf(160), buffer.readDouble(), buffer.readVarInt()));
		}
		List<Timed> cooldowns = timed(buffer);
		List<Timed> grants = timed(buffer);
		Map<String, Double> values = new LinkedHashMap<>();
		for (int i = 0, n = count(buffer); i < n; i++) values.put(buffer.readUtf(160), buffer.readDouble());
		Map<String, String> texts = new LinkedHashMap<>();
		for (int i = 0, n = count(buffer); i < n; i++) texts.put(buffer.readUtf(160), buffer.readUtf(256));
		List<Timed> timers = timed(buffer);
		return new AbilityStatePayload(meters, cooldowns, grants, values, texts, timers);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(meters.size());
		for (Meter meter : meters) {
			buffer.writeUtf(meter.key(), 160);
			buffer.writeDouble(meter.value());
			buffer.writeVarInt(meter.pause());
		}
		writeTimed(buffer, cooldowns);
		writeTimed(buffer, grants);
		buffer.writeVarInt(values.size());
		values.forEach((key, value) -> {
			buffer.writeUtf(key, 160);
			buffer.writeDouble(value);
		});
		buffer.writeVarInt(texts.size());
		texts.forEach((key, value) -> {
			buffer.writeUtf(key, 160);
			buffer.writeUtf(value, 256);
		});
		writeTimed(buffer, timers);
	}

	private static int count(RegistryFriendlyByteBuf buffer) {
		int count = buffer.readVarInt();
		if (count < 0 || count > MAX_ENTRIES) throw new IllegalArgumentException("Too many ability state entries");
		return count;
	}

	private static List<Timed> timed(RegistryFriendlyByteBuf buffer) {
		List<Timed> list = new ArrayList<>();
		for (int i = 0, n = count(buffer); i < n; i++) {
			list.add(new Timed(buffer.readUtf(160), buffer.readVarInt(), buffer.readVarInt()));
		}
		return list;
	}

	private static void writeTimed(RegistryFriendlyByteBuf buffer, List<Timed> list) {
		buffer.writeVarInt(list.size());
		for (Timed timed : list) {
			buffer.writeUtf(timed.key(), 160);
			buffer.writeVarInt(timed.remaining());
			buffer.writeVarInt(timed.total());
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
