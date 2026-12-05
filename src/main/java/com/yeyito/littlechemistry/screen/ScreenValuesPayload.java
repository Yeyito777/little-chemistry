package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Changed binding values of the open generated screen (index into its binding list, raw value; "" = none). */
public record ScreenValuesPayload(int containerId, int[] indexes, String[] values) implements CustomPacketPayload {
	public static final Type<ScreenValuesPayload> TYPE = new Type<>(LittleChemistry.id("screen_values"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ScreenValuesPayload> CODEC =
			CustomPacketPayload.codec(ScreenValuesPayload::write, ScreenValuesPayload::read);
	static final int MAX_VALUE = 4_096;

	private static ScreenValuesPayload read(RegistryFriendlyByteBuf buffer) {
		int containerId = buffer.readVarInt();
		int count = buffer.readVarInt();
		if (count < 0 || count > 1_024) throw new IllegalArgumentException("Too many screen values");
		int[] indexes = new int[count];
		String[] values = new String[count];
		for (int i = 0; i < count; i++) {
			indexes[i] = buffer.readVarInt();
			values[i] = buffer.readUtf(MAX_VALUE);
		}
		return new ScreenValuesPayload(containerId, indexes, values);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(containerId);
		buffer.writeVarInt(indexes.length);
		for (int i = 0; i < indexes.length; i++) {
			buffer.writeVarInt(indexes[i]);
			String value = values[i] == null ? "" : values[i];
			buffer.writeUtf(value.length() > MAX_VALUE ? value.substring(0, MAX_VALUE) : value, MAX_VALUE);
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
