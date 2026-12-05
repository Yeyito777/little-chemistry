package com.yeyito.littlechemistry.content;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Live values an animation expression may read. Slots are fixed so a pose is one {@code double[]}; declared
 * {@code state.<name>} variables follow at {@link #COUNT} + their declaration index.
 */
public enum DynamicRigSource {
	/** Seconds since the entity was created, continuous between ticks. */
	TIME,
	/** Vanilla limb-swing phase; advances with distance walked (use {@code walk*38} as degrees, like vanilla 0.6662 rad). */
	WALK,
	/** 0..1 limb-swing strength: 0 standing, ~1 at full walking speed. */
	WALK_AMOUNT,
	/** 1 - walk_amount. */
	IDLE,
	/** Horizontal speed in blocks per second. */
	SPEED,
	/** Vertical speed in blocks per second, positive upward. */
	VERTICAL_SPEED,
	ON_GROUND,
	IN_WATER,
	/** 1 while something rides this entity. */
	RIDDEN,
	/** 0..1 melee swing progress. */
	ATTACK,
	/** 1 when just hurt, fading to 0. */
	HURT,
	/** Seconds since death began; 0 while alive. */
	DYING,
	/** Head yaw relative to the body, degrees. */
	HEAD_YAW,
	/** Head pitch, degrees, positive looking down. */
	HEAD_PITCH,
	/** Armor wearer is sneaking. */
	SNEAKING,
	/** Armor wearer is elytra-gliding. */
	GLIDING,
	/** Held item: 1 while its holder is using it (drawing, charging, eating, holding right-click). */
	USING,
	/** Held item: seconds the current use has lasted; 0 when not in use. */
	USE_TIME,
	/** Held item: 0..1 draw like a bow (full after one second) or a crossbow's charge progress. */
	PULL,
	/** Held item: crossbow charged with an arrow (1) or a firework (2), else 0. */
	CHARGED,
	/** 0..1 through the Minecraft day like a clock's dial, 0 at noon (sun angle / 360). */
	DAY_TIME,
	/** Held item: 1 in a hand (first or third person), 0 on the ground, in a frame, on a head, or in the GUI. */
	IN_HAND,
	/** Held item: 1 in the local player's first-person view. Player forms: 1 while posing first-person hands. */
	FIRST_PERSON,
	/** Placed block: 1 while it receives redstone power. */
	POWERED,
	/** Placed block: strongest redstone signal it receives, 0..15. */
	SIGNAL,
	/** Placed block: blocks from its centre to the nearest player (64 when none is that close). */
	PLAYER_DISTANCE,
	/** Placed block: a fixed 0..1 value from its position, to desynchronize identical blocks. */
	SEED,
	/** Placed block: 1 while its visual state is {@code open} (a storage block someone is viewing). */
	OPENED,
	/** Entity: 1 while the mob is fighting (vanilla's aggressive flag, set while chasing a target), else 0. */
	AGGRESSIVE,
	/** Player forms: 1 while sprinting. */
	SPRINTING,
	/** Player forms: 1 while swimming (the crawl/swim pose). Entities: 1 while in water off the ground. */
	SWIMMING,
	/** Player forms: 1 while flying with flight abilities (creative or a form's {@code fly}). Entities: 1 while a
	 * flying mob or a flying mount is in the air. */
	FLYING,
	/** Player forms: seconds since this form became active on the player. */
	FORM_TIME,
	/** Entity: 1 while a pet sits (its owner's sit command). */
	SITTING,
	/** Entity: 1 while it is a baby (breeding creatures). */
	BABY,
	/** Entity: 1 while a mount wears a saddle. */
	SADDLED,
	/** Entity: a boss's current phase index (0 = first). */
	BOSS_PHASE;

	public static final int COUNT = values().length;
	public static final Set<DynamicRigSource> ENTITY = entitySources();
	/** What a worn piece can see from the wearer's render state. */
	public static final Set<DynamicRigSource> ARMOR = EnumSet.of(TIME, WALK, WALK_AMOUNT, IDLE, IN_WATER, ATTACK, HURT,
			HEAD_YAW, HEAD_PITCH, SNEAKING, GLIDING);
	/** What a held item's model can see from its holder and display context. */
	public static final Set<DynamicRigSource> ITEM = EnumSet.of(TIME, SPEED, VERTICAL_SPEED, ON_GROUND, IN_WATER, ATTACK,
			SNEAKING, USING, USE_TIME, PULL, CHARGED, DAY_TIME, IN_HAND, FIRST_PERSON);
	/** What a player form's pose and body add-ons can see from the player. */
	public static final Set<DynamicRigSource> PLAYER = EnumSet.of(TIME, WALK, WALK_AMOUNT, IDLE, SPEED, VERTICAL_SPEED,
			ON_GROUND, IN_WATER, ATTACK, HURT, HEAD_YAW, HEAD_PITCH, SNEAKING, GLIDING, USING, USE_TIME, DAY_TIME,
			FIRST_PERSON, SPRINTING, SWIMMING, FLYING, FORM_TIME);
	/** What a placed block's rig can see; block rigs also read {@code spin.<state>}, see {@link #integrates}. */
	public static final Set<DynamicRigSource> BLOCK = EnumSet.of(TIME, DAY_TIME, POWERED, SIGNAL, PLAYER_DISTANCE, SEED,
			OPENED);
	public static final String STATE_PREFIX = "state.";
	/** {@code spin.<state>}: running integral of the (eased) state over seconds, so speed changes never jump. */
	public static final String SPIN_PREFIX = "spin.";

	/** Block rigs, the only source sets with {@link #POWERED}, additionally expose {@code spin.<state>} slots. */
	public static boolean integrates(Set<DynamicRigSource> allowed) {
		return allowed.contains(POWERED);
	}

	private static Set<DynamicRigSource> entitySources() {
		EnumSet<DynamicRigSource> sources = EnumSet.range(TIME, HEAD_PITCH);
		sources.add(DAY_TIME);
		sources.add(AGGRESSIVE);
		sources.add(SWIMMING);
		sources.add(FLYING);
		sources.add(SITTING);
		sources.add(BABY);
		sources.add(SADDLED);
		sources.add(BOSS_PHASE);
		return sources;
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public int slot() {
		return ordinal();
	}

	public static DynamicRigSource find(String name) {
		for (DynamicRigSource source : values()) if (source.serializedName().equals(name)) return source;
		return null;
	}

	public static String names(Set<DynamicRigSource> allowed) {
		StringBuilder result = new StringBuilder();
		for (DynamicRigSource source : allowed) {
			if (!result.isEmpty()) result.append(", ");
			result.append(source.serializedName());
		}
		return result.toString();
	}
}
