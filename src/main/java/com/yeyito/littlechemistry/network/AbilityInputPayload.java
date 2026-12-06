package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Ability input from a client that binds keys per ability. With {@code ability} set ({@code content:id}) that ability's
 * own key went down or up: the server fires exactly that ability when the player has it. With {@code ability} empty,
 * only the held state of Little Chemistry slot key {@code slot} (1-4) changed, for {@code Abilities.isKeyDown}; nothing
 * fires. Clients of 6.1.0 and older send {@link AbilityKeyPayload} instead, which the server still accepts.
 */
public record AbilityInputPayload(int slot, String ability, boolean down) implements CustomPacketPayload {
	public static final Type<AbilityInputPayload> TYPE = new Type<>(LittleChemistry.id("ability_input"));
	public static final StreamCodec<RegistryFriendlyByteBuf, AbilityInputPayload> CODEC =
			CustomPacketPayload.codec(AbilityInputPayload::write, AbilityInputPayload::read);
	public static final int MAX_ABILITY_LENGTH = 160;

	public AbilityInputPayload {
		ability = ability == null ? "" : ability;
	}

	public static AbilityInputPayload slot(int slot, boolean down) {
		return new AbilityInputPayload(slot, "", down);
	}

	public static AbilityInputPayload ability(String ability, boolean down) {
		return new AbilityInputPayload(0, ability, down);
	}

	private static AbilityInputPayload read(RegistryFriendlyByteBuf buffer) {
		return new AbilityInputPayload(buffer.readByte(), buffer.readUtf(MAX_ABILITY_LENGTH), buffer.readBoolean());
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByte(slot);
		buffer.writeUtf(ability, MAX_ABILITY_LENGTH);
		buffer.writeBoolean(down);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
