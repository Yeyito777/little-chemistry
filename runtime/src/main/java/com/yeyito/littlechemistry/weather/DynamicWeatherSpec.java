package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A content's invented weather: up to 4 {@link DynamicWeatherEvent events} (started naturally, by command, or by
 * behavior code) and up to 4 permanent {@link DynamicSkyObject sky objects} shown in {@code skyWhere} for as long as the
 * content exists (an extra moon, a ringed planet, a standing aurora). Any content kind may carry one.
 *
 * @param skyDimensions dimensions the permanent sky objects appear in ({@code overworld} by default)
 */
public record DynamicWeatherSpec(List<DynamicWeatherEvent> events, List<DynamicSkyObject> sky,
		List<String> skyDimensions) {
	public static final int MAX_EVENTS = 4;

	public DynamicWeatherSpec {
		events = events == null ? List.of() : List.copyOf(events);
		sky = sky == null ? List.of() : List.copyOf(sky);
		if (events.size() > MAX_EVENTS) ValidationProblems.report("A content has at most " + MAX_EVENTS + " weather events");
		if (sky.size() > DynamicSkyObject.MAX_PER_LIST) {
			ValidationProblems.report("A content has at most " + DynamicSkyObject.MAX_PER_LIST + " permanent sky objects");
		}
		Set<String> ids = new HashSet<>();
		for (DynamicWeatherEvent event : events) {
			if (!ids.add(event.id())) ValidationProblems.report("Duplicate weather event id " + event.id());
		}
		List<String> dimensions = new ArrayList<>();
		for (String raw : skyDimensions == null ? List.<String>of() : skyDimensions) {
			if (raw == null || raw.isBlank()) continue;
			String value = raw.strip().toLowerCase(java.util.Locale.ROOT);
			if (!value.contains(":")) value = "minecraft:" + value;
			if (!value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) ValidationProblems.report("Invalid sky dimension " + raw);
			dimensions.add(value);
		}
		skyDimensions = dimensions.isEmpty() ? List.of("minecraft:overworld") : List.copyOf(dimensions);
	}

	public static DynamicWeatherSpec of(DynamicWeatherEvent... events) {
		return new DynamicWeatherSpec(List.of(events), List.of(), List.of());
	}

	/** Permanent sky objects only. */
	public static DynamicWeatherSpec sky(DynamicSkyObject... objects) {
		return new DynamicWeatherSpec(List.of(), List.of(objects), List.of());
	}

	public DynamicWeatherSpec withEvent(DynamicWeatherEvent event) {
		List<DynamicWeatherEvent> next = new ArrayList<>(events);
		next.add(event);
		return new DynamicWeatherSpec(next, sky, skyDimensions);
	}

	/** A permanent sky object (shown while the content exists). */
	public DynamicWeatherSpec withSkyObject(DynamicSkyObject object) {
		List<DynamicSkyObject> next = new ArrayList<>(sky);
		next.add(object);
		return new DynamicWeatherSpec(events, next, skyDimensions);
	}

	/** Dimensions for the permanent sky objects ({@code overworld}, {@code the_nether}, {@code the_end}, or ids). */
	public DynamicWeatherSpec withSkyIn(String... dimensions) {
		return new DynamicWeatherSpec(events, sky, List.of(dimensions));
	}

	public boolean isEmpty() {
		return events.isEmpty() && sky.isEmpty();
	}

	public DynamicWeatherEvent event(String id) {
		for (DynamicWeatherEvent event : events) if (event.id().equals(id)) return event;
		return null;
	}
}
