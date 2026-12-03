package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.space.PlanetMapData;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The world's encoded {@link PlanetMapData}, sent once per join so the client can bake the planet seen from space. */
public record SpacePlanetPayload(byte[] mapBytes) implements CustomPacketPayload {
	public static final Type<SpacePlanetPayload> TYPE = new Type<>(LittleChemistry.id("space_planet"));
	public static final int MAX_BYTES = PlanetMapData.MAX_ENCODED_BYTES + 64;
	public static final StreamCodec<RegistryFriendlyByteBuf, SpacePlanetPayload> CODEC =
			CustomPacketPayload.codec(SpacePlanetPayload::write, SpacePlanetPayload::read);

	private static SpacePlanetPayload read(RegistryFriendlyByteBuf buffer) {
		return new SpacePlanetPayload(buffer.readByteArray(PlanetMapData.MAX_ENCODED_BYTES));
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByteArray(mapBytes);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
