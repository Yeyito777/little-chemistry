package com.yeyito.littlechemistry.content;

/** Which vanilla bucket and ambient sounds a generated fluid uses. */
public enum DynamicFluidSound {
	WATER("water"),
	LAVA("lava");

	private final String serializedName;

	DynamicFluidSound(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicFluidSound parse(String value) {
		for (DynamicFluidSound sound : values()) {
			if (sound.serializedName.equals(value)) return sound;
		}
		throw new IllegalArgumentException("Unknown fluid sound: " + value);
	}
}
