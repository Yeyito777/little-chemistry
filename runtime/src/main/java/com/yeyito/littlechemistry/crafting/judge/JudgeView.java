package com.yeyito.littlechemistry.crafting.judge;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What a player's open crafting menu shows about its request (synced per menu): the state, the request it answers, a
 * headline, the judge's reason and what is missing (station first). Hosts render it however they like.
 */
public record JudgeView(State state, String request, String headline, String reason, List<Need> needs) {
	public static final JudgeView IDLE = new JudgeView(State.IDLE, "", "", "", List.of());

	public JudgeView {
		state = state == null ? State.IDLE : state;
		request = request == null ? "" : request;
		headline = headline == null ? "" : headline;
		reason = reason == null ? "" : reason;
		needs = needs == null ? List.of() : List.copyOf(needs);
	}

	/** The view of a judgement: granted, being built, or refused with its needs (station first). */
	public static JudgeView of(String request, Judgement judgement) {
		return switch (judgement.verdict()) {
			case GRANT -> {
				ItemStack item = com.yeyito.littlechemistry.crafting.RecipeOutputs.prototype(judgement.item());
				String name = item.isEmpty() ? judgement.item() : com.yeyito.littlechemistry.crafting.ItemIdentity.realName(item);
				yield new JudgeView(State.GRANTED, request, (judgement.count() > 1 ? judgement.count() + " × " : "") + name,
						judgement.reason(), List.of());
			}
			case BUILD -> new JudgeView(State.BUILDING, request, judgement.name(), judgement.reason(), List.of());
			case REFUSE -> {
				List<Need> needs = new ArrayList<>();
				for (Requirement need : judgement.orderedNeeds()) {
					ItemStack icon = need.item() == null ? ItemStack.EMPTY
							: com.yeyito.littlechemistry.crafting.RecipeOutputs.displayStack(need.item());
					needs.add(new Need(need.kind(), need.name(), need.exists(), icon, need.goal(), need.description()));
				}
				String headline = needs.isEmpty() ? "Refused" : "Needs " + needs.getFirst().label();
				yield new JudgeView(State.REFUSED, request, headline, judgement.reason(), needs);
			}
		};
	}

	public static JudgeView judging(String request) {
		return new JudgeView(State.JUDGING, request, "Judging", "", List.of());
	}

	public static JudgeView failed(String request, String reason) {
		return new JudgeView(State.FAILED, request, "No answer", reason, List.of());
	}

	/** One missing thing: {@code icon} is the item when it exists ({@link ItemStack#EMPTY} otherwise). */
	public record Need(Requirement.Kind kind, String label, boolean exists, ItemStack icon, String goalId,
			String description) {
		public Need {
			icon = icon == null ? ItemStack.EMPTY : icon;
			goalId = goalId == null ? "" : goalId;
			description = description == null ? "" : description;
		}
	}

	public enum State {
		IDLE, JUDGING, GRANTED, BUILDING, REFUSED, READY, FAILED
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeByte(state.ordinal());
		buffer.writeUtf(request, 256);
		buffer.writeUtf(headline, 256);
		buffer.writeUtf(reason, 512);
		buffer.writeVarInt(needs.size());
		for (Need need : needs) {
			buffer.writeByte(need.kind().ordinal());
			buffer.writeUtf(need.label(), 128);
			buffer.writeBoolean(need.exists());
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, need.icon());
			buffer.writeUtf(need.goalId(), 128);
			buffer.writeUtf(need.description(), 256);
		}
	}

	public static JudgeView read(RegistryFriendlyByteBuf buffer) {
		State state = State.values()[Math.min(buffer.readByte(), State.values().length - 1)];
		String request = buffer.readUtf(256);
		String headline = buffer.readUtf(256);
		String reason = buffer.readUtf(512);
		int size = Math.min(buffer.readVarInt(), 16);
		List<Need> needs = new ArrayList<>(size);
		for (int index = 0; index < size; index++) {
			Requirement.Kind kind = Requirement.Kind.values()[Math.min(buffer.readByte(), Requirement.Kind.values().length - 1)];
			needs.add(new Need(kind, buffer.readUtf(128), buffer.readBoolean(),
					ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), buffer.readUtf(128), buffer.readUtf(256)));
		}
		return new JudgeView(state, request, headline, reason, needs);
	}
}
