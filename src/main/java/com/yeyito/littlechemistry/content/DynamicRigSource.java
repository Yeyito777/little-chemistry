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
	GLIDING;

	public static final int COUNT = values().length;
	public static final Set<DynamicRigSource> ENTITY = EnumSet.range(TIME, HEAD_PITCH);
	/** What a worn piece can see from the wearer's render state. */
	public static final Set<DynamicRigSource> ARMOR = EnumSet.of(TIME, WALK, WALK_AMOUNT, IDLE, IN_WATER, ATTACK, HURT,
			HEAD_YAW, HEAD_PITCH, SNEAKING, GLIDING);
	public static final String STATE_PREFIX = "state.";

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
