package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Starts, retunes, or stops one server-tracked sustained sound on a client: a behavior's loop or a jukebox song.
 * {@code entity} >= 0 binds it to that entity; otherwise it stays at {@code x, y, z}.
 */
public record DynamicSoundLoopPayload(int op, int loop, Identifier sound, int source, float volume, float pitch,
		int entity, double x, double y, double z, boolean looping) implements CustomPacketPayload {
	public static final int START = 0;
	public static final int UPDATE = 1;
	public static final int STOP = 2;
	public static final Type<DynamicSoundLoopPayload> TYPE = new Type<>(LittleChemistry.id("sound_loop"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DynamicSoundLoopPayload> CODEC =
			CustomPacketPayload.codec(DynamicSoundLoopPayload::write, DynamicSoundLoopPayload::read);

	public static DynamicSoundLoopPayload stop(int loop) {
		return new DynamicSoundLoopPayload(STOP, loop, LittleChemistry.id("none"), 0, 0, 0, -1, 0, 0, 0, false);
	}

	private static DynamicSoundLoopPayload read(RegistryFriendlyByteBuf buffer) {
		int op = buffer.readByte();
		int loop = buffer.readVarInt();
		if (op == STOP) return stop(loop);
		if (op == UPDATE) {
			return new DynamicSoundLoopPayload(op, loop, LittleChemistry.id("none"), 0, buffer.readFloat(),
					buffer.readFloat(), -1, 0, 0, 0, true);
		}
		return new DynamicSoundLoopPayload(op, loop, buffer.readIdentifier(), buffer.readByte(), buffer.readFloat(),
				buffer.readFloat(), buffer.readVarInt(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
				buffer.readBoolean());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByte(op);
		buffer.writeVarInt(loop);
		if (op == STOP) return;
		if (op == UPDATE) {
			buffer.writeFloat(volume);
			buffer.writeFloat(pitch);
			return;
		}
		buffer.writeIdentifier(sound);
		buffer.writeByte(source);
		buffer.writeFloat(volume);
		buffer.writeFloat(pitch);
		buffer.writeVarInt(entity);
		buffer.writeDouble(x);
		buffer.writeDouble(y);
		buffer.writeDouble(z);
		buffer.writeBoolean(looping);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
