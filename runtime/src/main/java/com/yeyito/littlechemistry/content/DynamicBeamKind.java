package com.yeyito.littlechemistry.content;

import java.util.Locale;

/** The shape a {@link DynamicBeamStyle} draws between its endpoints, or behind its anchor for trails. */
public enum DynamicBeamKind {
	/** A straight band (laser, tractor beam, light shaft); {@code wobble} makes it waver. */
	BEAM,
	/** Jagged electricity re-forked {@code wobbleSpeed} times a second, with side branches (tesla arcs, lightning). */
	ARC,
	/** A hanging line that sags by {@code sag} blocks and sways (tethers, ropes, chains, vines, leashes). */
	ROPE,
	/** A ribbon left behind a moving anchor for {@code trailTicks} (sword slashes, comet tails, projectile streaks). */
	TRAIL;

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicBeamKind parse(String value) {
		for (DynamicBeamKind kind : values()) if (kind.serializedName().equals(value)) return kind;
		throw new IllegalArgumentException("Unknown beam kind: " + value);
	}
}
