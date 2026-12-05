package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Every running weather event on the server (all dimensions); sent on join and whenever one starts, stops, or moves. */
public record WeatherStatePayload(List<ActiveWeather> active) implements CustomPacketPayload {
	public static final int MAX = 256;
	public static final Type<WeatherStatePayload> TYPE = new Type<>(LittleChemistry.id("weather_state"));
	public static final StreamCodec<RegistryFriendlyByteBuf, WeatherStatePayload> CODEC =
			CustomPacketPayload.codec(WeatherStatePayload::write, WeatherStatePayload::read);

	public WeatherStatePayload {
		active = List.copyOf(active.subList(0, Math.min(active.size(), MAX)));
	}

	private static WeatherStatePayload read(RegistryFriendlyByteBuf buffer) {
		int count = Math.min(buffer.readVarInt(), MAX);
		List<ActiveWeather> active = new ArrayList<>(count);
		for (int i = 0; i < count; i++) active.add(ActiveWeather.read(buffer));
		return new WeatherStatePayload(active);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(active.size());
		for (ActiveWeather weather : active) weather.write(buffer);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
