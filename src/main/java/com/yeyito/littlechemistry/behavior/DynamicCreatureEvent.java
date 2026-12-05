package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Something the engine's creature mechanics just did to a generated mob, for {@link CreatureEventBehavior}.
 *
 * @param player the player involved (the tamer, the owner giving a command, the rider, whoever bred it), or null
 * @param other  the other entity involved (the other parent, the summoned minion), or null
 * @param phase  BOSS_PHASE: the new phase index (0 = first)
 * @param name   BOSS_PHASE: the phase name; COMMAND: {@code follow}, {@code sit}, or {@code guard}
 */
public record DynamicCreatureEvent(Kind kind, @Nullable Player player, @Nullable Entity other, int phase, String name) {
	public enum Kind {
		/** A player tamed it (player = new owner). */
		TAMED,
		/** A taming attempt failed this time (player = who tried). */
		TAME_FAILED,
		/** Its owner cycled its command (name = follow, sit, or guard). */
		COMMAND,
		/** Fired on each new baby (entity = the baby, other = one parent, player = who fed them, or null). */
		BRED,
		/** A baby became an adult. */
		GREW_UP,
		/** A boss entered a phase (phase, name); also fires for phase 0 the first time a player is near. */
		BOSS_PHASE,
		/** A boss summoned a minion (other = the minion). */
		MINION_SUMMONED,
		/** A player got on (player = rider). */
		MOUNTED,
		/** A saddle was put on it (player = who saddled it). */
		SADDLED
	}

	public DynamicCreatureEvent {
		if (kind == null) throw new IllegalArgumentException("Creature event kind is required");
		if (name == null) name = "";
	}

	public static DynamicCreatureEvent of(Kind kind) {
		return new DynamicCreatureEvent(kind, null, null, 0, "");
	}

	public static DynamicCreatureEvent of(Kind kind, @Nullable Player player) {
		return new DynamicCreatureEvent(kind, player, null, 0, "");
	}

	public static DynamicCreatureEvent bred(Entity parent, @Nullable Entity otherParent, @Nullable Player cause) {
		return new DynamicCreatureEvent(Kind.BRED, cause, parent, 0, "");
	}
}
