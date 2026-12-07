package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Where a traveller lands in a level.
 *
 * @param kind   how the spot is chosen (see {@link Kind})
 * @param x      column / coordinate (FIXED, SAFE, RANDOM centre; RELATIVE offset)
 * @param y      height for FIXED (ignored by searches)
 * @param z      column / coordinate
 * @param radius RANDOM: how far from the centre (1-100000); SAFE/POINT: how far to search (default 24)
 * @param scale  RELATIVE: departure coordinates are multiplied by this (0.001-1000; nether-style 0.125 or 8)
 * @param tag    POINT: the kind of generator arrival point to use (null = any)
 * @param yaw    facing on arrival, or NaN to keep the traveller's
 * @param effect a free name for arrival effects (atmosphere transition, see RealmTravelEvents); null = default
 * @param sound  sound event played at the arrival, or null
 */
public record DynamicRealmArrival(Kind kind, double x, double y, double z, int radius, double scale,
		@Nullable String tag, float yaw, @Nullable String effect, @Nullable String sound) {
	public enum Kind {
		/** Safe ground near (x, z): dry floor with two free blocks above, else a platform is built. */
		SAFE,
		/** A generator-provided arrival point near (x, z) (with {@code tag}), else SAFE. */
		POINT,
		/** Exactly (x, y, z); nothing is searched or built. */
		FIXED,
		/** The departure position times {@code scale} plus (x, y, z), then made safe. */
		RELATIVE,
		/** A random column within {@code radius} of (x, z), then made safe. */
		RANDOM,
		/** Back where the traveller entered the level they are leaving from (else the world spawn). */
		RETURN,
		/** The world's spawn point (or the player's own respawn point when set). */
		SPAWN;

		public String serialized() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Kind parse(String value) {
			for (Kind kind : values()) if (kind.serialized().equals(value)) return kind;
			throw new IllegalArgumentException("Unknown arrival kind " + value);
		}
	}

	public DynamicRealmArrival {
		if (kind == null) kind = Kind.SAFE;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
				|| Math.abs(x) > 29_000_000 || Math.abs(z) > 29_000_000 || Math.abs(y) > 4096) {
			ValidationProblems.report("Arrival coordinates must be finite and inside the world");
		}
		if (radius < 0 || radius > 100_000) ValidationProblems.report("Arrival radius must be 0-100000");
		if (!(scale >= 0.001 && scale <= 1000)) ValidationProblems.report("Arrival scale must be 0.001-1000");
		if (tag != null && tag.isBlank()) tag = null;
		if (effect != null && effect.isBlank()) effect = null;
		if (sound != null && sound.isBlank()) sound = null;
		if (sound != null) sound = RealmText.id(sound, "arrival sound", false);
	}

	/** Safe ground near x/z 0 (the default). */
	public static DynamicRealmArrival safe() {
		return safe(0, 0);
	}

	public static DynamicRealmArrival safe(double x, double z) {
		return new DynamicRealmArrival(Kind.SAFE, x, 0, z, 24, 1, null, Float.NaN, null, null);
	}

	/** The level generator's arrival point of {@code tag} (null = any) nearest x/z 0. */
	public static DynamicRealmArrival point(@Nullable String tag) {
		return new DynamicRealmArrival(Kind.POINT, 0, 0, 0, 64, 1, tag, Float.NaN, null, null);
	}

	public static DynamicRealmArrival fixed(double x, double y, double z) {
		return new DynamicRealmArrival(Kind.FIXED, x, y, z, 0, 1, null, Float.NaN, null, null);
	}

	/** Departure position times {@code scale}, made safe. */
	public static DynamicRealmArrival relative(double scale) {
		return new DynamicRealmArrival(Kind.RELATIVE, 0, 0, 0, 24, scale, null, Float.NaN, null, null);
	}

	public static DynamicRealmArrival random(double x, double z, int radius) {
		return new DynamicRealmArrival(Kind.RANDOM, x, 0, z, radius, 1, null, Float.NaN, null, null);
	}

	public static DynamicRealmArrival returnPoint() {
		return new DynamicRealmArrival(Kind.RETURN, 0, 0, 0, 0, 1, null, Float.NaN, null, null);
	}

	public static DynamicRealmArrival spawn() {
		return new DynamicRealmArrival(Kind.SPAWN, 0, 0, 0, 0, 1, null, Float.NaN, null, null);
	}

	public DynamicRealmArrival near(double newX, double newZ) {
		return new DynamicRealmArrival(kind, newX, y, newZ, radius, scale, tag, yaw, effect, sound);
	}

	public DynamicRealmArrival offset(double dx, double dy, double dz) {
		return new DynamicRealmArrival(kind, dx, dy, dz, radius, scale, tag, yaw, effect, sound);
	}

	public DynamicRealmArrival withRadius(int value) {
		return new DynamicRealmArrival(kind, x, y, z, value, scale, tag, yaw, effect, sound);
	}

	public DynamicRealmArrival facing(float degrees) {
		return new DynamicRealmArrival(kind, x, y, z, radius, scale, tag, degrees, effect, sound);
	}

	/** Names the arrival effect (e.g. an atmosphere transition of the destination). */
	public DynamicRealmArrival withEffect(@Nullable String name) {
		return new DynamicRealmArrival(kind, x, y, z, radius, scale, tag, yaw, name, sound);
	}

	public DynamicRealmArrival withSound(@Nullable String id) {
		return new DynamicRealmArrival(kind, x, y, z, radius, scale, tag, yaw, effect, id);
	}
}
