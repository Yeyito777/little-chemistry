package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.worldgen.DynamicBiomeFilter;

import java.util.ArrayList;
import java.util.List;

import static com.yeyito.littlechemistry.weather.DynamicPrecipitation.range;

/**
 * One invented weather event (acid rain, an ash fall, a blood moon, a meteor shower). It is on either everywhere in a
 * dimension or in a local zone (a radius around a block or an entity) and only ever shows and acts where {@code where}
 * allows (dimension and biomes) and, for precipitation and exposure, under open sky.
 *
 * <p>Natural occurrence: {@code chancePerDay} is the chance it starts on its own during one Minecraft day (0 = only
 * commands and behavior code start it; 0.05 is about once in 20 days, 0.5 every other day). It starts only when
 * {@code time} and {@code requires} hold, never while another natural event runs in that dimension, lasts
 * {@code minSeconds}-{@code maxSeconds}, and a natural {@code NIGHT}/{@code DAY} event ends when its window closes.</p>
 *
 * @param fadeSeconds    fade in and out, 0-60
 * @param vanilla        vanilla weather set when it starts everywhere (KEEP leaves it)
 * @param skyObjects     up to 4 sky objects shown while it is on
 * @param loopSound      a {@code "loop": true} sound of this content (or a vanilla sound id) heard everywhere it is on
 * @param randomSound    a one-shot played at random nearby points about every {@code randomSoundSeconds}
 * @param tickInterval   ticks between {@code WeatherTickBehavior}/{@code WeatherExposureBehavior} calls, 1-200
 * @param announce       tell affected players when it starts and ends (action bar)
 */
public record DynamicWeatherEvent(
		String id,
		String displayName,
		DynamicBiomeFilter where,
		int minSeconds,
		int maxSeconds,
		float fadeSeconds,
		float chancePerDay,
		Time time,
		Condition requires,
		Vanilla vanilla,
		DynamicPrecipitation precipitation,
		DynamicSkyTint sky,
		List<DynamicSkyObject> skyObjects,
		String loopSound,
		float loopVolume,
		String randomSound,
		float randomSoundSeconds,
		float randomSoundVolume,
		int tickInterval,
		boolean announce
) {
	public static final int MAX_SECONDS = 72_000;

	/** When a natural start may happen (and, for natural events, when they must end). */
	public enum Time { ANY, DAY, NIGHT }

	/** The vanilla weather a natural start needs. */
	public enum Condition { ANY, CLEAR, RAIN, THUNDER }

	/** Vanilla weather set when the event starts everywhere in a dimension. */
	public enum Vanilla { KEEP, CLEAR, RAIN, THUNDER }

	public DynamicWeatherEvent {
		if (id == null || !id.matches("[a-z][a-z0-9_]{0,31}")) {
			ValidationProblems.report("Weather event id \"" + id + "\" is invalid; use [a-z][a-z0-9_]{0,31}");
			id = "invalid";
		}
		if (displayName == null || displayName.isBlank()) {
			ValidationProblems.report("Weather event " + id + " needs a display name");
			displayName = id;
		}
		displayName = displayName.strip();
		if (displayName.length() > 40 || displayName.chars().anyMatch(Character::isISOControl)) {
			ValidationProblems.report("Weather event " + id + " display name is one line of at most 40 characters");
			displayName = displayName.substring(0, Math.min(40, displayName.length()));
		}
		if (where == null) where = DynamicBiomeFilter.overworld();
		if (minSeconds < 5 || minSeconds > MAX_SECONDS || maxSeconds < minSeconds || maxSeconds > MAX_SECONDS) {
			ValidationProblems.report("Weather event " + id + " duration must satisfy 5 <= minSeconds <= maxSeconds <= "
					+ MAX_SECONDS);
			minSeconds = Math.clamp(minSeconds, 5, MAX_SECONDS);
			maxSeconds = Math.clamp(maxSeconds, minSeconds, MAX_SECONDS);
		}
		fadeSeconds = range(fadeSeconds, 0, 60, "Weather fadeSeconds");
		chancePerDay = range(chancePerDay, 0, 1, "Weather chancePerDay");
		if (time == null) time = Time.ANY;
		if (requires == null) requires = Condition.ANY;
		if (vanilla == null) vanilla = Vanilla.KEEP;
		skyObjects = skyObjects == null ? List.of() : List.copyOf(skyObjects);
		if (skyObjects.size() > DynamicSkyObject.MAX_PER_LIST) {
			ValidationProblems.report("Weather event " + id + " has more than " + DynamicSkyObject.MAX_PER_LIST
					+ " sky objects");
		}
		loopSound = blankToNull(loopSound);
		randomSound = blankToNull(randomSound);
		loopVolume = range(loopVolume, 0, 2, "Weather loopVolume");
		randomSoundVolume = range(randomSoundVolume, 0, 4, "Weather randomSoundVolume");
		if (randomSound != null) randomSoundSeconds = range(randomSoundSeconds, 0.5F, 600, "Weather randomSoundSeconds");
		if (tickInterval < 1 || tickInterval > 200) {
			ValidationProblems.report("Weather tickInterval must be 1-200 ticks");
			tickInterval = Math.clamp(tickInterval, 1, 200);
		}
	}

	/** A 1-5 minute event that never starts on its own (start it from commands or behavior code). */
	public static DynamicWeatherEvent of(String id, String displayName) {
		return new DynamicWeatherEvent(id, displayName, DynamicBiomeFilter.overworld(), 60, 300, 6, 0, Time.ANY,
				Condition.ANY, Vanilla.KEEP, null, null, List.of(), null, 1, null, 20, 1, 20, true);
	}

	/** Duration range in seconds when started without an explicit length (and when it occurs naturally). */
	public DynamicWeatherEvent lasting(int minimumSeconds, int maximumSeconds) {
		return new DynamicWeatherEvent(id, displayName, where, minimumSeconds, maximumSeconds, fadeSeconds,
				chancePerDay, time, requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume,
				randomSound, randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	/** Starts on its own with this chance per Minecraft day (0-1). */
	public DynamicWeatherEvent natural(float chance) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chance, time,
				requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent at(Time value) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				value, requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent requiring(Condition value) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, value, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	/** Dimensions and biomes where it shows and acts (default: the overworld, every biome). */
	public DynamicWeatherEvent in(DynamicBiomeFilter value) {
		return new DynamicWeatherEvent(id, displayName, value, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent withVanilla(Vanilla value) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, value, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent withFade(float seconds) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, seconds, chancePerDay, time,
				requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent withPrecipitation(DynamicPrecipitation value) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, value, sky, skyObjects, loopSound, loopVolume, randomSound, randomSoundSeconds,
				randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent withSky(DynamicSkyTint value) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, value, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	public DynamicWeatherEvent withSkyObject(DynamicSkyObject value) {
		List<DynamicSkyObject> next = new ArrayList<>(skyObjects);
		next.add(value);
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, sky, next, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, announce);
	}

	/** A sustained ambience heard by everyone it affects (a {@code "loop": true} content sound or a vanilla id). */
	public DynamicWeatherEvent withLoopSound(String sound, float volume) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, sky, skyObjects, sound, volume, randomSound, randomSoundSeconds,
				randomSoundVolume, tickInterval, announce);
	}

	/** A one-shot (distant boom, hiss, howl) at random points 8-40 blocks away, about every {@code seconds}. */
	public DynamicWeatherEvent withRandomSound(String sound, float seconds, float volume) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, sound, seconds, volume,
				tickInterval, announce);
	}

	public DynamicWeatherEvent withTickInterval(int ticks) {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, ticks, announce);
	}

	/** No action-bar announcement when it starts or ends. */
	public DynamicWeatherEvent silent() {
		return new DynamicWeatherEvent(id, displayName, where, minSeconds, maxSeconds, fadeSeconds, chancePerDay,
				time, requires, vanilla, precipitation, sky, skyObjects, loopSound, loopVolume, randomSound,
				randomSoundSeconds, randomSoundVolume, tickInterval, false);
	}

	public int fadeTicks() {
		return Math.round(fadeSeconds * 20);
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}
}
