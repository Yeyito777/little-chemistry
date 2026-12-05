package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.content.DynamicContentType;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Real-time light the content casts on the world around it while it is carried: in either hand of any living entity,
 * worn in an armor slot, lying on the ground or flying as a thrown item, or (for a generated entity) the entity itself.
 * The level is a block-light level like a torch's 14; the colour tints the lit blocks ({@code 0xFFFFFF} = plain white).
 *
 * @param level 1..15 block light at the source, falling off by one per block
 * @param color RGB tint of the light ({@code 0xFFFFFF} for none)
 * @param when  the situations in which it shines
 */
public record DynamicLightSpec(int level, int color, Set<When> when) {
	public static final int WHITE = 0xFFFFFF;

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
		return new DynamicLightSpec(level, color, set);
	}

	public DynamicLightSpec withColor(int value) {
		return new DynamicLightSpec(level, value, when);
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
