package com.yeyito.littlechemistry.content;

import java.util.Locale;

/**
 * One animated channel of a bone. Each non-null axis is an expression ({@link DynamicRigExpression}) evaluated every
 * frame: rotation adds degrees to the rest rotation, position adds pixels to the rest pivot, scale multiplies the
 * bone (and its children) by the value. Null axes keep the rest pose.
 */
public record DynamicRigAnimation(String bone, Target target, String x, String y, String z) {
	public enum Target {
		ROTATION, POSITION, SCALE;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Target parse(String value) {
			for (Target target : values()) if (target.serializedName().equals(value)) return target;
			throw new IllegalArgumentException("Animation target must be rotation, position or scale, not: " + value);
		}
	}

	public DynamicRigAnimation {
		if (bone == null || bone.isBlank()) throw new IllegalArgumentException("Animation requires a bone ID");
		if (target == null) throw new IllegalArgumentException("Animation '" + bone + "' requires a target");
		x = blankToNull(x);
		y = blankToNull(y);
		z = blankToNull(z);
		if (x == null && y == null && z == null) {
			throw new IllegalArgumentException("Animation '" + bone + "." + target.serializedName() + "' animates no axis");
		}
	}

	public String axis(int index) {
		return switch (index) {
			case 0 -> x;
			case 1 -> y;
			default -> z;
		};
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
