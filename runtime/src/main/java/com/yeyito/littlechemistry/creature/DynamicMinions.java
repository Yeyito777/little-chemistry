package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.runtime.Engine;

import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.resources.Identifier;

/**
 * Minions a boss phase summons around the boss: {@code count} when the phase starts, then one more every
 * {@code everySeconds} (0 = never) while fewer than {@code maxAlive} of them live. {@code entity} is a vanilla living
 * entity id ({@code minecraft:vex}) or {@code little_chemistry:<name>} of an invented entity. Minions are the boss's
 * allies and start on its target.
 */
public record DynamicMinions(Identifier entity, int count, int everySeconds, int maxAlive) {
	public DynamicMinions {
		if (entity == null) ValidationProblems.report("Minions need an entity id");
		if (count < 0 || count > 8) ValidationProblems.report("Minion count must be 0-8");
		if (everySeconds < 0 || everySeconds > 600) ValidationProblems.report("Minion everySeconds must be 0-600");
		if (maxAlive < 1 || maxAlive > 16) ValidationProblems.report("Minion maxAlive must be 1-16");
	}

	public static DynamicMinions of(String entity, int count, int everySeconds, int maxAlive) {
		Identifier id = entity == null ? null : Identifier.tryParse(entity);
		if (id == null) ValidationProblems.report("Invalid minion entity id: " + entity);
		return new DynamicMinions(id == null ? Identifier.withDefaultNamespace("zombie") : id, count, everySeconds,
				maxAlive);
	}

	public boolean generated() {
		return Engine.NAMESPACE.equals(entity.getNamespace());
	}
}
