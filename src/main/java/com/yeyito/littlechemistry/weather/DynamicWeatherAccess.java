package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import org.jspecify.annotations.Nullable;

/** The one place weather reads a definition's spec (null when it has none). */
public final class DynamicWeatherAccess {
	private DynamicWeatherAccess() {
	}

	public static @Nullable DynamicWeatherSpec spec(@Nullable DynamicContentDefinition definition) {
		if (definition == null) return null;
		DynamicWeatherSpec spec = definition.weather();
		return spec == null || spec.isEmpty() ? null : spec;
	}
}
