package com.yeyito.littlechemistry.network;

import com.yeyito.littlechemistry.crafting.judge.GoalView;
import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Server to client: the world's goals as this player sees them (whole list, on join and on every change). */
public record CraftGoalsPayload(List<GoalView> goals) implements CustomPacketPayload {
	public static final int MAX_GOALS = 512;
	public static final Type<CraftGoalsPayload> TYPE = new Type<>(Engine.id("craft_goals"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CraftGoalsPayload> CODEC =
			CustomPacketPayload.codec(CraftGoalsPayload::write, CraftGoalsPayload::read);

	public CraftGoalsPayload {
		goals = goals == null ? List.of() : List.copyOf(goals.subList(0, Math.min(goals.size(), MAX_GOALS)));
	}

	private static CraftGoalsPayload read(RegistryFriendlyByteBuf buffer) {
		int size = Math.min(buffer.readVarInt(), MAX_GOALS);
		List<GoalView> goals = new ArrayList<>(size);
		for (int index = 0; index < size; index++) goals.add(GoalView.read(buffer));
		return new CraftGoalsPayload(goals);
	}

	private void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(goals.size());
		for (GoalView goal : goals) goal.write(buffer);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
