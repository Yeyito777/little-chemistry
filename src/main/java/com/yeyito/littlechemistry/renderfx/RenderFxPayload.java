package com.yeyito.littlechemistry.renderfx;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Starts or stops one beam or trail on a client. {@code durationTicks} 0 lasts until a stop (or an entity endpoint is
 * gone); {@code ageTicks} is how long it already ran when sent to a player who came into range late.
 */
public record RenderFxPayload(boolean start, int handle, String content, String style, BeamEndpoint from,
		BeamEndpoint to, int durationTicks, int ageTicks, int seed) implements CustomPacketPayload {
	public static final Type<RenderFxPayload> TYPE = new Type<>(LittleChemistry.id("render_fx"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RenderFxPayload> CODEC =
			CustomPacketPayload.codec(RenderFxPayload::write, RenderFxPayload::read);
	private static final BeamEndpoint NONE = BeamEndpoint.at(0, 0, 0);

	static RenderFxPayload stop(int handle) {
		return new RenderFxPayload(false, handle, "", "", NONE, NONE, 0, 0, 0);
	}

	RenderFxPayload aged(int age) {
		return new RenderFxPayload(start, handle, content, style, from, to, durationTicks, age, seed);
	}

	private static RenderFxPayload read(RegistryFriendlyByteBuf buffer) {
		boolean start = buffer.readBoolean();
		int handle = buffer.readVarInt();
		if (!start) return stop(handle);
		return new RenderFxPayload(true, handle, buffer.readUtf(64), buffer.readUtf(32), BeamEndpoint.read(buffer),
				BeamEndpoint.read(buffer), buffer.readVarInt(), buffer.readVarInt(), buffer.readInt());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeBoolean(start);
		buffer.writeVarInt(handle);
		if (!start) return;
		buffer.writeUtf(content, 64);
		buffer.writeUtf(style, 32);
		from.write(buffer);
		to.write(buffer);
		buffer.writeVarInt(durationTicks);
		buffer.writeVarInt(ageTicks);
		buffer.writeInt(seed);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
