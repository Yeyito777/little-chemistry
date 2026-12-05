package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Checks a talking-NPC persona: structurally on every definition, and against the running game in {@code verify}. */
public final class NpcVerification {
	private NpcVerification() {
	}

	/** Only a non-vehicle generated entity may talk. */
	public static void validateFor(DynamicNpcSpec npc, DynamicContentType type, DynamicEntityProperties entity) {
		if (npc == null) return;
		if (type != DynamicContentType.ENTITY || entity == null) {
			throw new IllegalArgumentException("Only a generated entity can be a talking NPC (builder.npc on an entity)");
		}
		if (entity.vehicle() != null) {
			throw new IllegalArgumentException("A vehicle cannot be a talking NPC; make the driver or owner a separate "
					+ "entity");
		}
	}

	/**
	 * Every problem with the persona at once: unknown item ids ({@code exists} answers for registered items and
	 * existing generated content; {@code self} is this result's own id), and the rig states NPC chat drives.
	 */
	public static List<String> problems(DynamicNpcSpec npc, DynamicEntityModel model, String self,
			Predicate<String> exists) {
		List<String> problems = new ArrayList<>();
		if (npc == null) return problems;
		for (String id : new java.util.LinkedHashSet<>(npc.itemIds())) {
			if (id.equals(LittleChemistry.MOD_ID + ":" + self)) continue;
			if (!exists.test(id)) {
				problems.add("NPC item '" + id + "' does not exist: use a vanilla item id (minecraft:...) or "
						+ "little_chemistry:<name> of existing generated content");
			}
		}
		if (npc.trades().isEmpty() && npc.gifts().isEmpty() && npc.knowledge().isBlank() && npc.goals().isBlank()) {
			problems.add("NPC '" + npc.name() + "' has nothing to talk about: give it knowledge or goals (and trades "
					+ "or gifts when it deals in things)");
		}
		if (npc.personality().isBlank() || npc.speakingStyle().isBlank()) {
			problems.add("NPC '" + npc.name() + "' needs a personality and a speaking style");
		}
		if (model != null && model.usesRig()) {
			for (String state : model.rig().states()) {
				if (state.equals(NpcConversations.FOLLOW_STATE)) {
					problems.add("Rig state '" + state + "' is reserved for NPC chat");
				}
			}
		}
		return problems;
	}
}
