package com.yeyito.littlechemistry.trait;

/** What a trait's optional value means: none, a number (a level, ticks, power, mana), or a short word (a metal's type). */
public enum DynamicTraitType {
	/** Present or absent; any value is ignored. */
	FLAG,
	/** A number; absent value reads as 1. */
	NUMBER,
	/** A short word such as {@code iron}; absent value reads as "". */
	TEXT;

	public String serializedName() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}

	public static DynamicTraitType parse(String value) {
		for (DynamicTraitType type : values()) if (type.serializedName().equals(value)) return type;
		throw new IllegalArgumentException("Unknown trait value type: " + value + " (flag, number, or text)");
	}
}
