package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.content.DynamicContentType;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Real-time light the content casts on the world around it while it is carried: in either hand of any living entity,
 * worn in an armor slot, lying on the ground or flying as a thrown item, or (for a generated entity) the entity itself.
 * The level is a block-light level like a torch's 14; the colour tints the lit blocks ({@code 0xFFFFFF} = plain white).
 * <p>
 * Optionally the light follows a state the behavior sets: an item's {@code DynamicHeldState} value (per stack, saved
 * and synced with it) or a generated entity's state key. Then it shines only while that value is above 0, at
 * {@code level} times the value clamped to 0..1, and (with a {@code dimColor}) shifts from {@code dimColor} at low
 * values to {@code color} at 1.
 *
 * @param level    1..15 block light at the source, falling off by one per block
 * @param color    RGB tint of the light ({@code 0xFFFFFF} for none)
 * @param when     the situations in which it shines
 * @param state    the state key that switches and scales it, or null to always shine
 * @param dimColor RGB tint at low state values, or -1 to keep {@code color}
 */
public record DynamicLightSpec(int level, int color, Set<When> when, String state, int dimColor) {
	public static final int WHITE = 0xFFFFFF;
	public static final int NO_DIM_COLOR = -1;

	/** Where the content must be for its light to shine. */
	public enum When {
		/** In the main or off hand of any living entity (players, mobs, armor stands). */
		HELD,
		/** In a head, chest, legs, or feet slot. */
		WORN,
		/** As a dropped item entity, a thrown item (snowball-style projectiles), or in an item frame. */
		DROPPED,
		/** The generated entity itself (entity content only). */
		SELF;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static When parse(String value) {
			for (When when : values()) if (when.serializedName().equals(value)) return when;
			throw new IllegalArgumentException("Unknown light situation '" + value + "' (held, worn, dropped, self)");
		}
	}

	public DynamicLightSpec {
		if (level < 1 || level > 15) throw new IllegalArgumentException("Light level must be 1-15, not " + level);
		if ((color & 0xFF000000) != 0) {
			throw new IllegalArgumentException("Light color is RGB (0xRRGGBB) without alpha");
		}
		if (when == null || when.isEmpty()) {
			throw new IllegalArgumentException("Light needs at least one situation (held, worn, dropped, self)");
		}
		when = Set.copyOf(EnumSet.copyOf(when));
		if (state != null && !state.matches("[a-z][a-z0-9_]{0,31}")) {
			throw new IllegalArgumentException("Light state '" + state + "' must be a state key like \"lit\" ([a-z][a-z0-9_]*)");
		}
		if (dimColor != NO_DIM_COLOR && (dimColor & 0xFF000000) != 0) {
			throw new IllegalArgumentException("Light dimColor is RGB (0xRRGGBB) without alpha");
		}
		if (dimColor != NO_DIM_COLOR && state == null) {
			throw new IllegalArgumentException("dimColor needs whileState(\"key\"): it is the colour at low state values");
		}
	}

	public DynamicLightSpec(int level, int color, Set<When> when) {
		this(level, color, when, null, NO_DIM_COLOR);
	}

	/** Light whenever held, worn, or dropped, in white. */
	public static DynamicLightSpec of(int level) {
		return new DynamicLightSpec(level, WHITE, EnumSet.of(When.HELD, When.WORN, When.DROPPED));
	}

	/** Light whenever held, worn, or dropped, tinted. */
	public static DynamicLightSpec of(int level, int color) {
		return new DynamicLightSpec(level, color, EnumSet.of(When.HELD, When.WORN, When.DROPPED));
	}

	public DynamicLightSpec withWhen(When... situations) {
		EnumSet<When> set = EnumSet.noneOf(When.class);
		for (When situation : situations) set.add(situation);
		return new DynamicLightSpec(level, color, set, state, dimColor);
	}

	public DynamicLightSpec withColor(int value) {
		return new DynamicLightSpec(level, value, when, state, dimColor);
	}

	/**
	 * Shines only while the stack's (or entity's) state {@code key} is above 0, at {@code level} times the value clamped
	 * to 0..1: behavior sets {@code DynamicHeldState.set(stack, key, 1)} for full light, 0.3 for a faint glow, 0 for dark.
	 */
	public DynamicLightSpec whileState(String key) {
		return new DynamicLightSpec(level, color, when, key, dimColor);
	}

	/** With {@link #whileState}: the colour at low state values, blending to {@code color} at 1 (embers to flame). */
	public DynamicLightSpec dimColor(int value) {
		return new DynamicLightSpec(level, color, when, state, value);
	}

	public boolean stateDriven() {
		return state != null;
	}

	/** Light level at a state value (0 = dark); the plain level when the light follows no state. */
	public int levelAt(double value) {
		if (state == null) return level;
		double scale = Double.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0;
		return scale <= 0 ? 0 : Math.max(1, (int) Math.round(level * scale));
	}

	/** Light colour at a state value. */
	public int colorAt(double value) {
		if (state == null || dimColor == NO_DIM_COLOR) return color;
		double t = Double.isFinite(value) ? Math.max(0, Math.min(1, value)) : 0;
		int r = mix(dimColor >> 16 & 0xFF, color >> 16 & 0xFF, t);
		int g = mix(dimColor >> 8 & 0xFF, color >> 8 & 0xFF, t);
		int b = mix(dimColor & 0xFF, color & 0xFF, t);
		return r << 16 | g << 8 | b;
	}

	/** This light as it shines at a state value: a plain (state-free) light, or null when dark. */
	public DynamicLightSpec at(double value) {
		if (state == null) return this;
		int lit = levelAt(value);
		return lit <= 0 ? null : new DynamicLightSpec(lit, colorAt(value), when);
	}

	private static int mix(int from, int to, double t) {
		return (int) Math.round(from + (to - from) * t);
	}

	public boolean shines(When situation) {
		return when.contains(situation);
	}

	public boolean tinted() {
		return color != WHITE;
	}

	void validateFor(DynamicContentType type) {
		if (type == DynamicContentType.ENTITY) {
			if (when.contains(When.WORN) || when.contains(When.DROPPED) || when.contains(When.HELD)) {
				throw new IllegalArgumentException("An entity's light shines as 'self'; held/worn/dropped are for items");
			}
		} else if (when.contains(When.SELF)) {
			throw new IllegalArgumentException("Light 'self' is only for generated entities; items use held, worn, dropped");
		}
		if (type != DynamicContentType.ARMOR && type != DynamicContentType.ENTITY && when.equals(Set.of(When.WORN))) {
			throw new IllegalArgumentException("Only armor can be worn; give this light held and/or dropped");
		}
	}
}
