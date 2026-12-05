package com.yeyito.littlechemistry.dimension;

/** How a realm's sky is drawn. */
public enum DynamicSkybox {
	/** Overworld sky: sky colour, sun, moon, stars by time of day. */
	OVERWORLD("overworld"),
	/** The End's starry texture sky with its flashes. */
	END("end"),
	/** No sky at all (fog colour only), as under a ceiling. */
	NONE("none");

	private final String serialized;

	DynamicSkybox(String serialized) {
		this.serialized = serialized;
	}

	public String serialized() {
		return serialized;
	}
}
