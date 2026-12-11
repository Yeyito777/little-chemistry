package com.yeyito.littlechemistry.crafting.judge;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A goal as a player's client sees it; {@code mine} when this player asked for it. */
public record GoalView(String id, String name, String description, String station, boolean made, ItemStack icon,
		boolean mine, List<String> neededFor) {
	public GoalView {
		icon = icon == null ? ItemStack.EMPTY : icon;
		neededFor = neededFor == null ? List.of() : List.copyOf(neededFor);
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeUtf(id, 128);
		buffer.writeUtf(name, 128);
		buffer.writeUtf(description, 512);
		buffer.writeUtf(station, 128);
		buffer.writeBoolean(made);
		ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, icon);
		buffer.writeBoolean(mine);
		buffer.writeVarInt(neededFor.size());
		for (String needed : neededFor) buffer.writeUtf(needed, 256);
	}

	public static GoalView read(RegistryFriendlyByteBuf buffer) {
		String id = buffer.readUtf(128);
		String name = buffer.readUtf(128);
		String description = buffer.readUtf(512);
		String station = buffer.readUtf(128);
		boolean made = buffer.readBoolean();
		ItemStack icon = ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer);
		boolean mine = buffer.readBoolean();
		int size = Math.min(buffer.readVarInt(), 32);
		List<String> needed = new ArrayList<>(size);
		for (int index = 0; index < size; index++) needed.add(buffer.readUtf(256));
		return new GoalView(id, name, description, station, made, icon, mine, needed);
	}
}
