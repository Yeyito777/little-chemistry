package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ambience.AmbienceCondition;
import com.yeyito.littlechemistry.ambience.AmbienceEngine;
import com.yeyito.littlechemistry.ambience.AmbienceLayer;
import com.yeyito.littlechemistry.ambience.AmbienceStinger;
import com.yeyito.littlechemistry.ambience.AtmosphereLight;
import com.yeyito.littlechemistry.ambience.AtmosphereLook;
import com.yeyito.littlechemistry.ambience.DynamicAtmosphere;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.dimension.DynamicDimensionSpec;
import com.yeyito.littlechemistry.dimension.DynamicRealmBiome;
import com.yeyito.littlechemistry.sound.DynamicSound;
import com.yeyito.littlechemistry.sound.SoundAnalysis;
import com.yeyito.littlechemistry.sound.SoundRecipe;
import com.yeyito.littlechemistry.sound.SoundSynth;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * A realm atmosphere for a model that cannot hear or walk in it: {@code atmosphere.wav} (40 s of the bed and stingers
 * as the engine would mix them, all conditions taken as met except time in the dimension), its waveform/spectrogram
 * sheet, a timeline of stinger firings, and {@code atmosphere-look.png} (fog over distance, the lightmap of every
 * block/sky light level by day and night, and the screen grade on a test card, each vanilla beside the look).
 */
public final class AtmospherePreview {
	static final float SECONDS = 40;
	private static final int RATE = SoundRecipe.SAMPLE_RATE;

	private AtmospherePreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		DynamicDimensionSpec spec = content.dimension();
		if (spec == null || spec.atmosphere().isNone()) return sheets;
		DynamicAtmosphere atmosphere = spec.atmosphere();
		Files.createDirectories(directory);
		StringBuilder text = new StringBuilder("Atmosphere listing:\n").append(atmosphere.describe());
		if (!atmosphere.beds().isEmpty() || !atmosphere.stingers().isEmpty()) {
			Audio audio = render(atmosphere, content.sounds());
			Path wav = directory.resolve("atmosphere.wav");
			Files.write(wav, SoundAnalysis.wav(audio.samples()));
			SoundAnalysis.Report report = SoundAnalysis.analyze(audio.samples(), false);
			ImageIO.write(SoundAnalysis.image("atmosphere bed + stingers, " + (int) SECONDS + " s", audio.samples(), report),
					"png", directory.resolve("atmosphere-audio.png").toFile());
			text.append(audio.notes());
			text.append(String.format(Locale.ROOT, "mix: peak %.1f dB, RMS %.1f dB%n", report.peakDb(), report.rmsDb()));
			text.append("files: atmosphere.wav, atmosphere-audio.png\n");
			sheets.add(new ContentPreview.Sheet("atmosphere-audio.png", "the realm's sound bed and stingers mixed for "
					+ (int) SECONDS + " s as one listener hears them (conditions taken as met, except seconds in the "
					+ "dimension; stingers fade with distance; a stinger that has not fired by 8-34 s is fired once on purpose; "
					+ "vanilla sounds are not rendered here). " + text));
		}
		boolean listed = !sheets.isEmpty();
		look(spec).writePng(directory.resolve("atmosphere-look.png"));
		sheets.add(new ContentPreview.Sheet("atmosphere-look.png", "left vanilla, right with the look, after its fade: "
				+ "top, the ground at 0-256 blocks under the fog with the sky above; middle, the lightmap: brightness of "
				+ "block light 0-15 (left to right) by sky light 0-15 (bottom to top) at noon and at midnight with the "
				+ "Brightness slider at 0.5 (Moody 0, Bright 1); bottom, a test card through the tint, grade, vignette, "
				+ "and grain. " + (listed ? "Look: " + atmosphere.look().describe() : text)));
		return sheets;
	}

	// ---- audio

	record Audio(float[] samples, String notes) {
	}

	/** Renders the mix with the real engine and a fixed seed. Package-private for tests. */
	static Audio render(DynamicAtmosphere atmosphere, List<DynamicSound> ownSounds) {
		DynamicAtmosphere met = conditionsMet(atmosphere);
		int frames = Math.round(SECONDS * RATE);
		float[] mix = new float[frames];
		StringBuilder notes = new StringBuilder();
		Map<String, float[]> rendered = new HashMap<>();
		List<String> missing = new ArrayList<>();
		AmbienceEngine engine = new AmbienceEngine(met, 0xA7305L, 0);
		PreviewProbe probe = new PreviewProbe();
		List<String> timeline = new ArrayList<>();
		float step = 0.05F;
		int blockFrames = Math.round(step * RATE);
		// A stinger rarer than the mix never fires naturally in it: each one still silent by its audition time is fired
		// once then (spread over 8-34 s) so its balance against the bed can be heard.
		int stingerCount = met.stingers().size();
		boolean[] heard = new boolean[stingerCount];
		double[] auditionAt = new double[stingerCount];
		for (int index = 0; index < stingerCount; index++) {
			auditionAt[index] = 8 + (stingerCount == 1 ? 0 : index * 26.0 / (stingerCount - 1));
		}
		int[] at = {0};
		boolean[] auditioning = {false};
		AmbienceEngine.Sink sink = firing -> {
			float[] pcm = pcm(firing.sound(), ownSounds, rendered, missing);
			float volume = firing.audibleVolume() * met.volume();
			timeline.add(String.format(Locale.ROOT, "%5.1f s  %s%s  %s  vol %.2f  %s%s", at[0] / (double) RATE,
					firing.stinger().id(), firing.echo() > 0 ? " echo " + firing.echo() : "", firing.sound(), volume,
					place(firing), auditioning[0] ? "  (audition)" : ""));
			heard[met.stingers().indexOf(firing.stinger())] = true;
			if (pcm != null) add(mix, pcm, at[0], volume, firing.pitch(), false);
			return true;
		};
		int[] auditioned = new int[stingerCount];
		for (int frame = 0; frame < frames; frame += blockFrames) {
			double time = frame / (double) RATE;
			probe.seconds = (float) time;
			at[0] = frame;
			engine.tick(step, probe, sink);
			for (int index = 0; index < stingerCount; index++) {
				if (heard[index] || time < auditionAt[index]) continue;
				auditioning[0] = true;
				if (engine.fireNow(met.stingers().get(index).id(), sink)) auditioned[index]++;
				auditioning[0] = false;
				heard[index] = true;
			}
			for (int index = 0; index < met.beds().size(); index++) {
				AmbienceLayer layer = met.beds().get(index);
				float[] pcm = pcm(layer.sound(), ownSounds, rendered, missing);
				if (pcm == null) continue;
				float volume = engine.layerVolume(index, probe);
				if (volume <= 0) continue;
				addLoop(mix, pcm, frame, Math.min(frames, frame + blockFrames), volume, layer.pitch());
			}
		}
		for (int index = 0; index < atmosphere.stingers().size(); index++) {
			AmbienceStinger stinger = atmosphere.stingers().get(index);
			long count = timeline.stream().filter(line -> line.contains(" " + stinger.id() + "  ")
					&& !line.endsWith("(audition)")).count();
			notes.append(String.format(Locale.ROOT, "stinger %s fired %d time(s) in %d s (expected ~%.1f while its "
					+ "condition holds)%s%n", stinger.id(), count, (int) SECONDS, stinger.perMinute() * SECONDS / 60,
					auditioned[index] > 0 ? "; auditioned once (fired on purpose, marked in the timeline) to hear it" : ""));
		}
		if (!timeline.isEmpty()) {
			notes.append("timeline (stingers and echoes):\n");
			for (String line : timeline.subList(0, Math.min(40, timeline.size()))) notes.append("  ").append(line).append('\n');
		}
		if (!missing.isEmpty()) {
			notes.append("not rendered here (vanilla or unknown sounds; heard in game): ").append(String.join(", ", missing))
					.append('\n');
		}
		return new Audio(mix, notes.toString());
	}

	private static String place(AmbienceEngine.Firing firing) {
		return switch (firing.stinger().placement()) {
			case HEAD -> "in the head";
			case AT_BLOCK -> "at a nearby " + String.join("|", firing.stinger().blocks());
			default -> String.format(Locale.ROOT, "%.0f blocks %s%s", firing.distance(), firing.relativeToView()
					? "behind" : "at " + Math.round(((firing.angle() % 360) + 360) % 360) + " deg",
					Math.abs(firing.elevation()) >= 1 ? String.format(Locale.ROOT, ", %+.0f up", firing.elevation()) : "");
		};
	}

	private static @Nullable float[] pcm(String reference, List<DynamicSound> ownSounds, Map<String, float[]> cache,
			List<String> missing) {
		if (cache.containsKey(reference)) return cache.get(reference);
		DynamicSound sound = null;
		if (!reference.contains(":")) {
			int slash = reference.indexOf('/');
			if (slash < 0) {
				for (DynamicSound own : ownSounds) if (own.id().equals(reference)) sound = own;
			} else {
				DynamicContentDefinition definition = DynamicContentCatalog.find(reference.substring(0, slash));
				sound = definition == null ? null : definition.sound(reference.substring(slash + 1));
			}
		}
		float[] samples = null;
		if (sound != null) {
			try {
				samples = SoundSynth.render(sound.recipe());
			} catch (RuntimeException failed) {
				samples = null;
			}
		}
		if (samples == null && !missing.contains(reference)) missing.add(reference);
		cache.put(reference, samples);
		return samples;
	}

	private static void add(float[] mix, float[] pcm, int start, float volume, float pitch, boolean loop) {
		double position = 0;
		for (int index = start; index < mix.length; index++) {
			int base = (int) position;
			if (base + 1 >= pcm.length) break;
			double fraction = position - base;
			mix[index] += (float) ((pcm[base] * (1 - fraction) + pcm[base + 1] * fraction) * volume);
			position += pitch;
		}
	}

	private static void addLoop(float[] mix, float[] pcm, int from, int to, float volume, float pitch) {
		for (int index = from; index < to; index++) {
			double position = (index * (double) pitch) % pcm.length;
			int base = (int) position;
			double fraction = position - base;
			float next = pcm[(base + 1) % pcm.length];
			mix[index] += (float) ((pcm[base] * (1 - fraction) + next * fraction) * volume);
		}
	}

	/** The atmosphere with every condition met except its time-in-dimension window. */
	static DynamicAtmosphere conditionsMet(DynamicAtmosphere atmosphere) {
		List<AmbienceLayer> beds = new ArrayList<>();
		for (AmbienceLayer layer : atmosphere.beds()) beds.add(layer.when(timeOnly(layer.when())));
		List<AmbienceStinger> stingers = new ArrayList<>();
		for (AmbienceStinger stinger : atmosphere.stingers()) stingers.add(stinger.when(timeOnly(stinger.when())));
		return new DynamicAtmosphere(beds, stingers, atmosphere.look(), atmosphere.music(), atmosphere.vanillaAmbience(),
				atmosphere.volume(), atmosphere.transitions(), atmosphere.entry(), atmosphere.exit());
	}

	private static AmbienceCondition timeOnly(AmbienceCondition condition) {
		AmbienceCondition result = AmbienceCondition.ALWAYS;
		if (condition.minSeconds() > 0) result = result.after(condition.minSeconds());
		if (condition.maxSeconds() > 0) result = result.before(condition.maxSeconds());
		return result;
	}

	/** A listener alone, still, in the dark, with every value at 1 (only time matters after {@link #timeOnly}). */
	static final class PreviewProbe implements AmbienceCondition.Probe {
		float seconds;

		@Override
		public int light() {
			return 0;
		}

		@Override
		public double eyeY() {
			return 64;
		}

		@Override
		public double nearestPlayer() {
			return Double.POSITIVE_INFINITY;
		}

		@Override
		public boolean moving() {
			return false;
		}

		@Override
		public float stillSeconds() {
			return seconds;
		}

		@Override
		public float secondsInDimension() {
			return seconds;
		}

		@Override
		public boolean inBiome(List<String> biomes) {
			return true;
		}

		@Override
		public boolean near(List<String> blocks, int radius) {
			return true;
		}

		@Override
		public boolean skyVisible() {
			return true;
		}

		@Override
		public long dayTime() {
			return 6000;
		}

		@Override
		public float value(String key) {
			return 1;
		}
	}

	// ---- look

	private static final int PANEL = 256;

	static PreviewImage look(DynamicDimensionSpec spec) {
		AtmosphereLook look = spec.atmosphere().look();
		DynamicRealmBiome biome = spec.biomes().isEmpty() ? DynamicRealmBiome.of("biome") : spec.biomes().getFirst();
		int labelGap = 20;
		PreviewImage image = new PreviewImage(PANEL * 2 + 12, 128 + 140 + 128 + labelGap * 3 + 8, PreviewImage.BACKGROUND);
		int y = 4;
		image.label("VANILLA", 4, y);
		image.label("LOOK", PANEL + 12, y);
		y += labelGap;
		fog(image, 0, y, spec, biome, AtmosphereLook.VANILLA);
		fog(image, PANEL + 8, y, spec, biome, look);
		y += 128 + 4;
		image.label("LIGHT NOON | MIDNIGHT", 4, y);
		y += labelGap - 4;
		lightmaps(image, 0, y, spec, AtmosphereLook.VANILLA);
		lightmaps(image, PANEL + 8, y, spec, look);
		y += 140;
		image.label("SCREEN", 4, y);
		y += labelGap - 4;
		card(image, 0, y, AtmosphereLook.VANILLA);
		card(image, PANEL + 8, y, look);
		return image;
	}

	private static void fog(PreviewImage image, int x0, int y0, DynamicDimensionSpec spec, DynamicRealmBiome biome,
			AtmosphereLook look) {
		boolean vanilla = look == AtmosphereLook.VANILLA;
		int fogColor = !vanilla && look.fogColor() >= 0 ? look.fogColor() : biome.fogColor();
		float vanillaEnd = biome.fogDistance() > 0 ? biome.fogDistance() : 192;
		float end = !vanilla && look.fogEnd() > 0 ? Math.min(vanillaEnd, look.fogEnd()) : vanillaEnd;
		float start = !vanilla && look.fogEnd() > 0 ? Math.min(end - 1, look.fogStart()) : end * 0.9F;
		int sky = !spec.openSky() ? fogColor : switch (vanilla ? AtmosphereLook.Sky.VANILLA : look.sky()) {
			case FOG -> fogColor;
			case COLOR -> look.skyColor();
			case VANILLA -> !vanilla && look.skyColor() >= 0 ? look.skyColor() : biome.skyColor();
		};
		int ground = 0x6a8a4a;
		for (int column = 0; column < PANEL; column++) {
			float distance = column;
			float fog = end <= start ? (distance >= end ? 1 : 0)
					: Math.max(0, Math.min(1, (distance - start) / (end - start)));
			int land = blend(ground, fogColor, fog);
			int horizon = blend(sky, fogColor, 0.6F);
			for (int row = 0; row < 128; row++) {
				int rgb = row < 64 ? blend(sky, horizon, row / 64F) : land;
				if (row >= 64 && column % 32 == 0) rgb = blend(0x303030, fogColor, fog);
				image.fill(x0 + column, y0 + row, 1, 1, rgb);
			}
		}
		image.text((int) end + "", x0 + Math.min(PANEL - 24, (int) end), y0 + 110, 0xFFFFFFFF);
	}

	private static void lightmaps(PreviewImage image, int x0, int y0, DynamicDimensionSpec spec, AtmosphereLook look) {
		float ambient = spec.sky().ambientLight();
		boolean daylight = spec.openSky();
		for (int panel = 0; panel < 2; panel++) {
			float skyFactor = !daylight ? 0 : panel == 0 ? 1 : 0.2F;
			for (int block = 0; block < 16; block++) {
				for (int sky = 0; sky < 16; sky++) {
					float[] rgb = AtmosphereLight.color(block, sky, skyFactor, ambient, AtmosphereLight.DEFAULT_GAMMA, look, 1);
					int color = Math.round(rgb[0] * 255) << 16 | Math.round(rgb[1] * 255) << 8 | Math.round(rgb[2] * 255);
					image.fill(x0 + panel * 128 + block * 8, y0 + (15 - sky) * 8, 8, 8, color);
				}
			}
		}
	}

	private static void card(PreviewImage image, int x0, int y0, AtmosphereLook look) {
		int[] bars = {0xc0c0c0, 0xc0c000, 0x00c0c0, 0x00c000, 0xc000c0, 0xc00000, 0x0000c0, 0x202020};
		SplittableRandom grain = new SplittableRandom(3);
		for (int y = 0; y < 128; y++) {
			for (int x = 0; x < PANEL; x++) {
				int rgb = y < 80 ? bars[x * bars.length / PANEL] : grey(x * 255 / (PANEL - 1));
				float r = ((rgb >> 16) & 255) / 255F, g = ((rgb >> 8) & 255) / 255F, b = (rgb & 255) / 255F;
				float luma = 0.299F * r + 0.587F * g + 0.114F * b;
				float[] c = {r, g, b};
				for (int i = 0; i < 3; i++) {
					float v = luma + (c[i] - luma) * look.saturation();
					v = (v - 0.5F) * look.contrast() + 0.5F + look.brightness();
					c[i] = Math.max(0, Math.min(1, v));
				}
				int out = Math.round(c[0] * 255) << 16 | Math.round(c[1] * 255) << 8 | Math.round(c[2] * 255);
				int tintAlpha = look.tint() >>> 24;
				if (tintAlpha > 0) out = blend(out, look.tint() & 0xFFFFFF, tintAlpha / 255F);
				if (look.vignette() > 0) {
					float dx = (x + 0.5F - PANEL / 2F) / (PANEL / 2F), dy = (y + 0.5F - 64) / 64F;
					float radius = (float) Math.sqrt(dx * dx + dy * dy) / (float) Math.sqrt(2);
					float t = Math.max(0, Math.min(1, (radius - 0.35F) / 0.65F));
					out = blend(out, look.vignetteColor(), t * t * (3 - 2 * t) * look.vignette());
				}
				if (look.grain() > 0) {
					int noise = grain.nextInt(256);
					out = blend(out, grey(noise), Math.abs(noise - 128) / 128F * look.grain() * 0.45F);
				}
				image.fill(x0 + x, y0 + y, 1, 1, out);
			}
		}
	}

	private static int grey(int v) {
		return v << 16 | v << 8 | v;
	}

	private static int blend(int from, int to, float t) {
		t = Math.max(0, Math.min(1, t));
		int r = Math.round(((from >> 16) & 255) + (((to >> 16) & 255) - ((from >> 16) & 255)) * t);
		int g = Math.round(((from >> 8) & 255) + (((to >> 8) & 255) - ((from >> 8) & 255)) * t);
		int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * t);
		return r << 16 | g << 8 | b;
	}
}
