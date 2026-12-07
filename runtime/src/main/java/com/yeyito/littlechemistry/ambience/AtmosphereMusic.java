package com.yeyito.littlechemistry.ambience;

import org.jspecify.annotations.Nullable;

/**
 * Background music in the dimension: a song of its own instead of the game's, or silence. Plays on the Music slider.
 *
 * @param sound    the song (an own sound id, {@code content/sound}, or a namespaced event such as
 *                 {@code minecraft:music.end}); null with {@code volume 0} is silence
 * @param minDelay seconds of quiet between plays, at least (0-1200)
 * @param maxDelay at most
 * @param volume   0-1 music volume (0 = silence: any song playing fades out on arrival)
 */
public record AtmosphereMusic(@Nullable String sound, float minDelay, float maxDelay, float volume) {
	public static final AtmosphereMusic SILENCE = new AtmosphereMusic(null, 0, 0, 0);

	public AtmosphereMusic {
		if (sound != null && sound.isBlank()) sound = null;
		if (sound != null) sound = AmbienceText.sound(sound, "music");
		minDelay = AmbienceText.range(minDelay, 0, 1200, "music minDelay");
		maxDelay = AmbienceText.range(maxDelay, minDelay, 1200, "music maxDelay");
		volume = AmbienceText.range(volume, 0, 1, "music volume");
	}

	/** {@code sound} as the dimension's music, 30-120 s apart. */
	public static AtmosphereMusic of(String sound) {
		return new AtmosphereMusic(sound, 30, 120, 1);
	}

	/** The game's own music at a lower volume (0-1). */
	public static AtmosphereMusic quieter(float volume) {
		return new AtmosphereMusic(null, 0, 0, volume);
	}

	public AtmosphereMusic withDelay(float minSeconds, float maxSeconds) {
		return new AtmosphereMusic(sound, minSeconds, maxSeconds, volume);
	}

	public AtmosphereMusic withVolume(float value) {
		return new AtmosphereMusic(sound, minDelay, maxDelay, value);
	}

	public boolean silent() {
		return volume <= 0;
	}

	public String describe() {
		if (silent()) return "silence (game music fades out)";
		return (sound == null ? "game music" : sound + " every " + AmbienceText.fmt(minDelay) + "-"
				+ AmbienceText.fmt(maxDelay) + " s") + (volume < 1 ? " at volume " + AmbienceText.fmt(volume) : "");
	}
}
