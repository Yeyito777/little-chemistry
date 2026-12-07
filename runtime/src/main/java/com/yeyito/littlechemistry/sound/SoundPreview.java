package com.yeyito.littlechemistry.sound;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Renders a content's sound for a model that cannot hear it: {@code sound_<id>.wav}, a {@code sound_<id>.png}
 * waveform/spectrogram, and a text report of the mix and of each voice alone.
 */
public final class SoundPreview {
	private SoundPreview() {
	}

	public record Result(String text, Path wav, Path png, long renderMillis) {
	}

	public static Result write(DynamicSound sound, Path directory) throws IOException {
		SoundRecipe recipe = sound.recipe();
		long started = System.nanoTime();
		float[] samples = SoundSynth.render(recipe);
		long millis = (System.nanoTime() - started) / 1_000_000;
		SoundAnalysis.Report report = SoundAnalysis.analyze(samples, recipe.loop());
		Files.createDirectories(directory);
		Path wav = directory.resolve("sound_" + sound.id() + ".wav");
		Path png = directory.resolve("sound_" + sound.id() + ".png");
		Files.write(wav, SoundAnalysis.wav(samples));
		ImageIO.write(SoundAnalysis.image(sound.id() + "  \"" + sound.subtitle() + "\"", samples, report), "png",
				png.toFile());
		StringBuilder text = new StringBuilder();
		text.append(String.format(Locale.ROOT, "## sound %s  \"%s\"  (category %s, range %.0f blocks%s%s)%n",
				sound.id(), sound.subtitle(), sound.category(), sound.range(),
				sound.roles().isEmpty() ? "" : ", roles " + String.join(" ", sound.roles().stream()
						.map(DynamicSoundRole::serializedName).toList()),
				sound.when() == null ? "" : ", when " + sound.when()));
		text.append(String.format(Locale.ROOT, "rendered in %d ms here (cost %s); %d voice instances%n", millis,
				SoundSynth.describeCost(recipe), recipe.instances()));
		text.append(report.text());
		if (recipe.voices().size() > 1) {
			float[][] stems = SoundSynth.renderStems(recipe);
			for (int index = 0; index < stems.length; index++) {
				text.append(voiceLine(index, recipe.voices().get(index), stems[index], recipe.loop()));
			}
		} else {
			text.append(voiceLine(0, recipe.voices().getFirst(), samples, recipe.loop()));
		}
		text.append("files: ").append(directory.getFileName()).append('/').append(png.getFileName())
				.append(" (Read it), ").append(directory.getFileName()).append('/').append(wav.getFileName())
				.append('\n');
		return new Result(text.toString(), wav, png, millis);
	}

	private static String voiceLine(int index, SoundRecipe.Voice voice, float[] stem, boolean loop) {
		double peak = 0, squares = 0;
		for (float sample : stem) {
			peak = Math.max(peak, Math.abs(sample));
			squares += (double) sample * sample;
		}
		if (peak < 1e-7) return "voice " + index + ": silent in the mix\n";
		SoundAnalysis.Report report = SoundAnalysis.analyze(stem, loop);
		StringBuilder line = new StringBuilder(String.format(Locale.ROOT,
				"voice %d (%s): peak %.1f dB, RMS %.1f dB, centroid %.0f Hz", index, voice.wave().name()
						.toLowerCase(Locale.ROOT), SoundAnalysis.db(peak), SoundAnalysis.db(Math.sqrt(squares
						/ stem.length)), report.centroidHz()));
		if (report.pitches().isEmpty()) {
			line.append(", unpitched");
		} else {
			line.append(", pitch: ");
			int shown = 0;
			for (SoundAnalysis.PitchEvent event : report.pitches()) {
				if (shown == 24) {
					line.append(" ... (").append(report.pitches().size() - 24).append(" more)");
					break;
				}
				if (shown++ > 0) line.append(", ");
				line.append(event.describe());
			}
		}
		line.append(", ").append(report.onsets().size()).append(" onsets\n");
		return line.toString();
	}
}
