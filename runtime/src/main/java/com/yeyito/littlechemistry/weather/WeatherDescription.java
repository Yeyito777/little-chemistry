package com.yeyito.littlechemistry.weather;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One plain line per weather event and permanent sky object, for the AI's description of existing content. */
public final class WeatherDescription {
	private WeatherDescription() {
	}

	public static List<String> lines(DynamicWeatherSpec spec) {
		List<String> lines = new ArrayList<>();
		for (DynamicWeatherEvent event : spec.events()) {
			StringBuilder line = new StringBuilder("event ").append(event.id()).append(" \"").append(event.displayName())
					.append("\" ").append(event.minSeconds()).append('-').append(event.maxSeconds()).append(" s");
			if (event.chancePerDay() > 0) {
				line.append(String.format(Locale.ROOT, ", natural %.3f/day", event.chancePerDay()));
				if (event.time() != DynamicWeatherEvent.Time.ANY) line.append(' ').append(lower(event.time()));
				if (event.requires() != DynamicWeatherEvent.Condition.ANY) line.append(" needs ").append(lower(event.requires()));
			}
			line.append(", in ").append(String.join("/", event.where().dimensions()));
			if (event.precipitation() != null) {
				DynamicPrecipitation p = event.precipitation();
				line.append(String.format(Locale.ROOT, ", %s #%06X", lower(p.style()), p.color()));
				if (p.particle() != null) line.append(" + ").append(p.particle());
			}
			if (event.sky() != null) line.append(", sky tint");
			for (DynamicSkyObject object : event.skyObjects()) line.append(", ").append(object(object));
			if (event.loopSound() != null) line.append(", loop ").append(event.loopSound());
			lines.add(line.toString());
		}
		for (DynamicSkyObject object : spec.sky()) {
			lines.add("permanent " + object(object) + " in " + String.join("/", spec.skyDimensions()));
		}
		return lines;
	}

	private static String object(DynamicSkyObject object) {
		return String.format(Locale.ROOT, "%s #%06X", lower(object.kind()), object.color());
	}

	private static String lower(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}
}
