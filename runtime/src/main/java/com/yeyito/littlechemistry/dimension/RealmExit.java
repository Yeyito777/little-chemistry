package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * How a traveller leaves a level through a {@link RealmLink}.
 *
 * @param kind   see {@link Kind}
 * @param x1     box corner (ENTER, TOUCH, USE; inclusive block coordinates, any order)
 * @param y      BELOW/ABOVE: the height; box corner y otherwise
 * @param ticks  TIMER: ticks spent in the level before leaving (1-1728000); otherwise the time a traveller must stay
 *               inside the exit before it fires (0 = at once)
 * @param portal PORTAL: the frame, activation item, and look of the portal (lit anywhere in the link's source level)
 */
public record RealmExit(Kind kind, int x1, int y1, int z1, int x2, int y2, int z2, int y, int ticks,
		@Nullable DynamicRealmPortal portal) {
	public enum Kind {
		/** A portal frame lit with an item, like a nether portal. */
		PORTAL,
		/** Walking into the box (a doorway, a trigger area). */
		ENTER,
		/** Touching the box's surface (walk into a wall, stand on a floor) even though it is solid. */
		TOUCH,
		/** Using (right-clicking) a block inside the box (a door, a button, a bed). */
		USE,
		/** Feet below {@code y} (falling through the floor / out of the world). */
		BELOW,
		/** Feet above {@code y}. */
		ABOVE,
		/** After {@code ticks} in the level. */
		TIMER,
		/** Only when code calls {@code RealmLinks.travel(entity, linkId)}. */
		API;

		public String serialized() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Kind parse(String value) {
			for (Kind kind : values()) if (kind.serialized().equals(value)) return kind;
			throw new IllegalArgumentException("Unknown exit kind " + value);
		}

		boolean boxed() {
			return this == ENTER || this == TOUCH || this == USE;
		}
	}

	public RealmExit {
		if (kind == null) kind = Kind.API;
		if (kind == Kind.PORTAL && portal == null) ValidationProblems.report("A portal exit needs a DynamicRealmPortal");
		if (kind != Kind.PORTAL) portal = null;
		if (kind.boxed()) {
			int ax = Math.min(x1, x2), bx = Math.max(x1, x2);
			int ay = Math.min(y1, y2), by = Math.max(y1, y2);
			int az = Math.min(z1, z2), bz = Math.max(z1, z2);
			x1 = ax; x2 = bx; y1 = ay; y2 = by; z1 = az; z2 = bz;
			long volume = (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
			if (volume > 1_000_000) ValidationProblems.report("An exit box holds at most 1,000,000 blocks");
		}
		if ((kind == Kind.BELOW || kind == Kind.ABOVE) && Math.abs(y) > 4096) ValidationProblems.report("Exit height must be -4096..4096");
		if (kind == Kind.TIMER && (ticks < 1 || ticks > 1_728_000)) ValidationProblems.report("A timer exit needs 1-1728000 ticks");
		if (ticks < 0 || ticks > 1_728_000) ValidationProblems.report("Exit ticks must be 0-1728000");
	}

	public static RealmExit portal(DynamicRealmPortal portal) {
		return new RealmExit(Kind.PORTAL, 0, 0, 0, 0, 0, 0, 0, 0, portal);
	}

	public static RealmExit enter(int x1, int y1, int z1, int x2, int y2, int z2) {
		return new RealmExit(Kind.ENTER, x1, y1, z1, x2, y2, z2, 0, 0, null);
	}

	public static RealmExit touch(int x1, int y1, int z1, int x2, int y2, int z2) {
		return new RealmExit(Kind.TOUCH, x1, y1, z1, x2, y2, z2, 0, 0, null);
	}

	public static RealmExit use(int x1, int y1, int z1, int x2, int y2, int z2) {
		return new RealmExit(Kind.USE, x1, y1, z1, x2, y2, z2, 0, 0, null);
	}

	public static RealmExit below(int y) {
		return new RealmExit(Kind.BELOW, 0, 0, 0, 0, 0, 0, y, 0, null);
	}

	public static RealmExit above(int y) {
		return new RealmExit(Kind.ABOVE, 0, 0, 0, 0, 0, 0, y, 0, null);
	}

	public static RealmExit timer(int ticks) {
		return new RealmExit(Kind.TIMER, 0, 0, 0, 0, 0, 0, 0, ticks, null);
	}

	public static RealmExit api() {
		return new RealmExit(Kind.API, 0, 0, 0, 0, 0, 0, 0, 0, null);
	}

	/** The traveller must stay in the exit this long before it fires. */
	public RealmExit after(int dwellTicks) {
		return new RealmExit(kind, x1, y1, z1, x2, y2, z2, y, kind == Kind.TIMER ? ticks : dwellTicks, portal);
	}

	/** Dwell time of box/height exits (TIMER uses ticks as its whole condition). */
	int dwell() {
		return kind == Kind.TIMER ? 0 : ticks;
	}
}
