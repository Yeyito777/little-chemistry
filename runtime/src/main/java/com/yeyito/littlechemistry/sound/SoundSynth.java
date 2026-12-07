package com.yeyito.littlechemistry.sound;

import java.util.Locale;

/**
 * Renders a {@link SoundRecipe} to mono PCM at {@link SoundRecipe#SAMPLE_RATE}. Pure Java with no Minecraft types:
 * the client, the {@code preview} tool, and tests all call it. Rendering is deterministic for a recipe (table sine,
 * seeded SplitMix noise, StrictMath for coefficients), so every client hears the same sound.
 *
 * <p>Loops render circularly: anything that rings past the loop end (releases, echoes, reverb tails) wraps into the
 * start, and effects run twice so the seam carries their steady state. The result repeats without a click.</p>
 */
public final class SoundSynth {
	private static final int SR = SoundRecipe.SAMPLE_RATE;
	private static final int TABLE_BITS = 12;
	private static final int TABLE_SIZE = 1 << TABLE_BITS;
	private static final float[] SINE = new float[TABLE_SIZE + 1];
	private static final int CONTROL_BLOCK = 32;

	static {
		for (int i = 0; i <= TABLE_SIZE; i++) SINE[i] = (float) StrictMath.sin(2 * Math.PI * i / TABLE_SIZE);
	}

	private SoundSynth() {
	}

	/** Normalized samples in [-1, 1]. Throws if the recipe renders silence. */
	public static float[] render(SoundRecipe recipe) {
		float[] mix = mixVoices(recipe, -1);
		boolean loop = recipe.loop();
		int frames = mix.length;
		dcBlock(mix, loop);
		if (recipe.echo() != null) echo(mix, recipe.echo(), loop);
		if (recipe.reverb() != null) reverb(mix, recipe.reverb(), loop);
		float scale = normalization(recipe, mix);
		for (int i = 0; i < frames; i++) mix[i] *= scale;
		if (!loop) {
			int fade = Math.min(frames / 4, SR / 125);
			for (int i = 0; i < fade; i++) mix[frames - 1 - i] *= (float) i / fade;
		}
		return mix;
	}

	/**
	 * Each voice alone, dry (no echo or reverb), at the level it has in the final mix: what {@code preview} analyzes
	 * per voice so the balance between voices is visible.
	 */
	public static float[][] renderStems(SoundRecipe recipe) {
		float[] mix = mixVoices(recipe, -1);
		dcBlock(mix, recipe.loop());
		if (recipe.echo() != null) echo(mix, recipe.echo(), recipe.loop());
		if (recipe.reverb() != null) reverb(mix, recipe.reverb(), recipe.loop());
		float scale = normalization(recipe, mix);
		float[][] stems = new float[recipe.voices().size()][];
		for (int voice = 0; voice < stems.length; voice++) {
			float[] stem = mixVoices(recipe, voice);
			for (int i = 0; i < stem.length; i++) stem[i] *= scale;
			stems[voice] = stem;
		}
		return stems;
	}

	private static float normalization(SoundRecipe recipe, float[] mix) {
		float max = 0;
		for (float sample : mix) {
			if (!Float.isFinite(sample)) throw new IllegalArgumentException("The sound renders invalid samples");
			max = Math.max(max, Math.abs(sample));
		}
		if (max < 1e-6F) {
			throw new IllegalArgumentException("The sound renders silence: check gains, envelopes, and that voices "
					+ "start before 'duration'");
		}
		return (float) (recipe.peak() / max);
	}

	/** Sums every voice ({@code only} < 0) or one voice, before effects and normalization. */
	private static float[] mixVoices(SoundRecipe recipe, int only) {
		int frames = recipe.frames();
		float[] mix = new float[frames];
		boolean loop = recipe.loop();
		for (int voiceIndex = 0; voiceIndex < recipe.voices().size(); voiceIndex++) {
			if (only >= 0 && voiceIndex != only) continue;
			SoundRecipe.Voice voice = recipe.voices().get(voiceIndex);
			SplitMix random = new SplitMix(recipe.seed() * 0x9E3779B97F4A7C15L + voiceIndex * 0xBF58476D1CE4E5B9L + 17);
			SoundRecipe.Repeat repeat = voice.repeat();
			for (int r = 0; r < repeat.count(); r++) {
				double start = voice.at() + r * repeat.every();
				if (repeat.jitter() > 0) start += (random.nextDouble() * 2 - 1) * repeat.jitter();
				double pitchOffset = repeat.pitchJitter() > 0 ? (random.nextDouble() * 2 - 1) * repeat.pitchJitter() : 0;
				double gainScale = repeat.gainJitter() > 0 ? 1 - random.nextDouble() * repeat.gainJitter() : 1;
				if (!loop && start >= recipe.duration()) break;
				if (loop && voice.isDrone(recipe.duration())) {
					renderDrone(voice, random.nextLong(), mix);
				} else if (voice.notes().isEmpty()) {
					renderInstance(voice, start, voice.length(), Double.NaN, gainScale, pitchOffset, random.nextLong(),
							mix, loop);
				} else {
					for (SoundRecipe.Note note : voice.notes()) {
						double noteStart = start + note.start();
						if (!loop && noteStart >= recipe.duration()) break;
						for (double frequency : note.frequencies()) {
							renderInstance(voice, noteStart, note.gate(), frequency, gainScale * note.velocity(),
									pitchOffset, random.nextLong(), mix, loop);
						}
					}
				}
			}
		}
		return mix;
	}

	/** 16-bit little-endian signed PCM of {@link #render}. */
	public static byte[] renderPcm16(SoundRecipe recipe) {
		return toPcm16(render(recipe));
	}

	public static byte[] toPcm16(float[] samples) {
		byte[] bytes = new byte[samples.length * 2];
		for (int i = 0; i < samples.length; i++) {
			int value = Math.round(Math.max(-1F, Math.min(1F, samples[i])) * 32767F);
			bytes[2 * i] = (byte) value;
			bytes[2 * i + 1] = (byte) (value >> 8);
		}
		return bytes;
	}

	// ------------------------------------------------------------------------------------------------------------

	/**
	 * A loop's continuous voice: two passes over the loop with only the second written, so filters reach their steady
	 * state, and whole cycles of the (constant) frequency, FM modulator, and LFOs per loop, so the seam is invisible.
	 */
	private static void renderDrone(SoundRecipe.Voice voice, long noiseSeed, float[] mix) {
		renderInstance(voice, 0, voice.length(), Double.NaN, 1, 0, noiseSeed, mix, true, true);
	}

	private static void renderInstance(SoundRecipe.Voice voice, double startSeconds, double gate, double noteFrequency,
			double gainScale, double pitchOffset, long noiseSeed, float[] mix, boolean loop) {
		renderInstance(voice, startSeconds, gate, noteFrequency, gainScale, pitchOffset, noiseSeed, mix, loop, false);
	}

	private static double fitCycles(double hz, double loopSeconds) {
		return Math.max(1, Math.round(hz * loopSeconds)) / loopSeconds;
	}

	private static void renderInstance(SoundRecipe.Voice voice, double startSeconds, double gate, double noteFrequency,
			double gainScale, double pitchOffset, long noiseSeed, float[] mix, boolean loop, boolean drone) {
		int frames = mix.length;
		double loopSeconds = (double) frames / SR;
		SoundRecipe.Envelope env = voice.env();
		double span = env.span(gate);
		int startFrame = (int) Math.round(startSeconds * SR);
		int length = (int) Math.ceil(span * SR);
		if (loop) length = Math.min(length, frames);
		int first = 0;
		if (startFrame < 0) {
			if (loop) {
				startFrame = Math.floorMod(startFrame, frames);
			} else {
				first = -startFrame;
			}
		}
		if (!loop) length = Math.min(length, frames - startFrame);
		if (drone) {
			startFrame = -frames;
			length = 2 * frames;
			first = 0;
		}
		if (length <= first) return;
		boolean constantPitch = !voice.freq().isCurve() && !voice.pitch().isCurve();
		double vibratoRate = voice.vibrato() == null ? 0 : drone ? fitCycles(voice.vibrato().rate(), loopSeconds)
				: voice.vibrato().rate();
		double tremoloRate = voice.tremolo() == null ? 0 : drone ? fitCycles(voice.tremolo().rate(), loopSeconds)
				: voice.tremolo().rate();

		SoundRecipe.Wave wave = voice.wave();
		SoundRecipe.Fm fm = voice.fm();
		SoundRecipe.Filter filter = voice.filter();
		SoundRecipe.Lfo vibrato = voice.vibrato();
		SoundRecipe.Lfo tremolo = voice.tremolo();
		double[] harmonics = voice.harmonics();
		double drive = voice.drive();
		double driveK = 1 + 8 * drive;
		double driveNorm = drive > 0 ? 1.0 / softClip(driveK) : 1;
		SplitMix noise = new SplitMix(noiseSeed);
		double pink0 = 0, pink1 = 0, pink2 = 0, pink3 = 0, pink4 = 0, pink5 = 0, pink6 = 0, brown = 0, crackle = 0;
		double phase = 0, modPhase = 0;
		double ic1 = 0, ic2 = 0, fa1 = 0, fa2 = 0, fa3 = 0, fk = 0;
		double frequency = 0, gainStart = 0, gainEnd = 0, widthValue = 0.5, index = 0;
		boolean noteSet = !Double.isNaN(noteFrequency);

		double modFrequency = 0;
		for (int i = first; i < length; i++) {
			double t = drone ? (double) (i % frames) / SR : (double) i / SR;
			if ((i - first) % CONTROL_BLOCK == 0) {
				double base = noteSet ? noteFrequency : voice.freq().at(t);
				double semis = voice.pitch().at(t) + pitchOffset;
				frequency = base * StrictMath.pow(2.0, semis / 12.0);
				modFrequency = fm == null ? 0 : frequency * fm.ratio();
				if (drone && constantPitch) {
					frequency = fitCycles(frequency, loopSeconds);
					modFrequency = fitCycles(modFrequency, loopSeconds);
				}
				gainStart = voice.gain().at(t);
				gainEnd = voice.gain().isCurve() ? voice.gain().at(t + (double) CONTROL_BLOCK / SR) : gainStart;
				widthValue = voice.width().at(t);
				if (fm != null) index = fm.index().at(t);
				if (filter != null) {
					double cutoff = Math.min(filter.cutoff().at(t), SR * 0.45);
					double g = StrictMath.tan(Math.PI * cutoff / SR);
					fk = 1.0 / filter.q();
					fa1 = 1.0 / (1.0 + g * (g + fk));
					fa2 = g * fa1;
					fa3 = g * fa2;
				}
			}
			double f = frequency;
			if (vibrato != null) f *= Math.exp(vibrato.depth() * sine(vibratoRate * t) * (Math.log(2) / 12.0));
			double dt = f / SR;
			double sample;
			if (wave.noise()) {
				double white = noise.nextDouble() * 2 - 1;
				sample = switch (wave) {
					case NOISE -> white;
					case PINK -> {
						pink0 = 0.99886 * pink0 + white * 0.0555179;
						pink1 = 0.99332 * pink1 + white * 0.0750759;
						pink2 = 0.96900 * pink2 + white * 0.1538520;
						pink3 = 0.86650 * pink3 + white * 0.3104856;
						pink4 = 0.55000 * pink4 + white * 0.5329522;
						pink5 = -0.7616 * pink5 - white * 0.0168980;
						double out = pink0 + pink1 + pink2 + pink3 + pink4 + pink5 + pink6 + white * 0.5362;
						pink6 = white * 0.115926;
						yield out * 0.11;
					}
					case BROWN -> {
						brown = (brown + 0.02 * white) / 1.02;
						yield brown * 3.5;
					}
					default -> { // CRACKLE: sparse random clicks; freq is the average number per second
						if (noise.nextDouble() < f / SR) crackle = (noise.nextDouble() * 2 - 1);
						else crackle *= 0.82;
						yield crackle;
					}
				};
			} else {
				double p = phase;
				if (fm != null) {
					double modDt = modFrequency * (f / Math.max(1e-9, frequency)) / SR;
					double modulator = basic(fm.wave(), modPhase, modDt, 0.5, false);
					p = p + index * modulator / (2 * Math.PI);
					p -= Math.floor(p);
					modPhase += modDt;
					modPhase -= Math.floor(modPhase);
				}
				if (wave == SoundRecipe.Wave.HARMONICS) {
					double sum = 0;
					for (int h = 0; h < harmonics.length; h++) {
						if (f * (h + 1) >= SR * 0.48) break;
						double amplitude = harmonics[h];
						if (amplitude == 0) continue;
						double hp = p * (h + 1);
						sum += amplitude * sine(hp - Math.floor(hp));
					}
					sample = sum;
				} else {
					sample = basic(wave, p, dt, widthValue, fm == null);
				}
				phase += dt;
				phase -= Math.floor(phase);
			}
			if (filter != null) {
				double v3 = sample - ic2;
				double v1 = fa1 * ic1 + fa2 * v3;
				double v2 = ic2 + fa2 * ic1 + fa3 * v3;
				ic1 = 2 * v1 - ic1;
				ic2 = 2 * v2 - ic2;
				sample = switch (filter.type()) {
					case LOWPASS -> v2;
					case BANDPASS -> v1 * fk;
					case HIGHPASS -> sample - fk * v1 - v2;
					case NOTCH -> sample - fk * v1;
				};
			}
			if (drive > 0) sample = softClip(sample * driveK) * driveNorm;
			double fraction = (double) ((i - first) % CONTROL_BLOCK) / CONTROL_BLOCK;
			double envelope = drone ? (env.curve() == null ? 1 : env.curve().at(t)) : env.at(t, gate);
			double amplitude = envelope * (gainStart + (gainEnd - gainStart) * fraction) * gainScale;
			if (tremolo != null) amplitude *= 1 - tremolo.depth() * (0.5 - 0.5 * sine(tremoloRate * t + 0.25));
			int target = startFrame + i;
			if (drone) {
				if (target < 0) continue;
			} else if (loop) {
				if (target >= frames) target -= frames;
				if (target >= frames) target %= frames;
			}
			mix[target] += (float) (sample * amplitude);
		}
	}

	private static double basic(SoundRecipe.Wave wave, double phase, double dt, double width, boolean bandLimit) {
		return switch (wave) {
			case SINE -> sine(phase);
			case TRIANGLE -> 1 - 4 * Math.abs(phase - 0.5);
			case SAW -> {
				double value = 2 * phase - 1;
				yield bandLimit ? value - polyBlep(phase, dt) : value;
			}
			case SQUARE -> {
				double value = phase < 0.5 ? 1 : -1;
				if (bandLimit) {
					value += polyBlep(phase, dt);
					double shifted = phase + 0.5;
					value -= polyBlep(shifted - Math.floor(shifted), dt);
				}
				yield value;
			}
			case PULSE -> {
				double value = phase < width ? 1 : -1;
				if (bandLimit) {
					value += polyBlep(phase, dt);
					double shifted = phase + 1 - width;
					value -= polyBlep(shifted - Math.floor(shifted), dt);
				}
				yield value;
			}
			default -> 0;
		};
	}

	private static double polyBlep(double t, double dt) {
		if (dt <= 0) return 0;
		if (t < dt) {
			double x = t / dt;
			return x + x - x * x - 1;
		}
		if (t > 1 - dt) {
			double x = (t - 1) / dt;
			return x * x + x + x + 1;
		}
		return 0;
	}

	/** Table sine of {@code cycles} (one period per unit). */
	static double sine(double cycles) {
		double wrapped = cycles - Math.floor(cycles);
		double position = wrapped * TABLE_SIZE;
		int index = (int) position;
		double fraction = position - index;
		return SINE[index] + (SINE[index + 1] - SINE[index]) * fraction;
	}

	private static double softClip(double x) {
		if (x > 3) return 1;
		if (x < -3) return -1;
		double x2 = x * x;
		return x * (27 + x2) / (27 + 9 * x2);
	}

	private static void dcBlock(float[] mix, boolean loop) {
		double r = 1 - 2 * Math.PI * 12.0 / SR;
		double x1 = 0, y1 = 0;
		int passes = loop ? 2 : 1;
		for (int pass = 0; pass < passes; pass++) {
			boolean write = pass == passes - 1;
			for (int i = 0; i < mix.length; i++) {
				double x = mix[i];
				double y = x - x1 + r * y1;
				x1 = x;
				y1 = y;
				if (write) mix[i] = (float) y;
			}
		}
	}

	private static void echo(float[] mix, SoundRecipe.Echo echo, boolean loop) {
		int delay = Math.max(1, (int) Math.round(echo.delay() * SR));
		float[] line = new float[delay];
		int cursor = 0;
		float[] dry = mix.clone();
		int passes = loop ? 2 : 1;
		for (int pass = 0; pass < passes; pass++) {
			boolean write = pass == passes - 1;
			for (int i = 0; i < mix.length; i++) {
				float delayed = line[cursor];
				line[cursor] = (float) (dry[i] + echo.feedback() * delayed);
				cursor = cursor + 1 == delay ? 0 : cursor + 1;
				if (write) mix[i] = (float) (dry[i] + echo.mix() * delayed);
			}
		}
	}

	private static final int[] COMBS = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
	private static final int[] ALLPASSES = {556, 441, 341, 225};

	/** Mono Freeverb: eight damped combs into four allpasses. */
	private static void reverb(float[] mix, SoundRecipe.Reverb reverb, boolean loop) {
		double feedback = 0.70 + 0.28 * reverb.room();
		double damp = reverb.damp() * 0.4;
		float[][] combs = new float[COMBS.length][];
		int[] combCursor = new int[COMBS.length];
		double[] combStore = new double[COMBS.length];
		for (int c = 0; c < COMBS.length; c++) combs[c] = new float[COMBS[c]];
		float[][] allpasses = new float[ALLPASSES.length][];
		int[] allCursor = new int[ALLPASSES.length];
		for (int a = 0; a < ALLPASSES.length; a++) allpasses[a] = new float[ALLPASSES[a]];
		float[] dry = mix.clone();
		int passes = loop ? 2 : 1;
		for (int pass = 0; pass < passes; pass++) {
			boolean write = pass == passes - 1;
			for (int i = 0; i < mix.length; i++) {
				double input = dry[i] * 0.015;
				double out = 0;
				for (int c = 0; c < COMBS.length; c++) {
					float[] buffer = combs[c];
					int k = combCursor[c];
					double value = buffer[k];
					combStore[c] = value * (1 - damp) + combStore[c] * damp;
					buffer[k] = (float) (input + combStore[c] * feedback);
					combCursor[c] = k + 1 == buffer.length ? 0 : k + 1;
					out += value;
				}
				for (int a = 0; a < ALLPASSES.length; a++) {
					float[] buffer = allpasses[a];
					int k = allCursor[a];
					double buffered = buffer[k];
					buffer[k] = (float) (out + buffered * 0.5);
					out = buffered - out;
					allCursor[a] = k + 1 == buffer.length ? 0 : k + 1;
				}
				if (write) mix[i] = (float) (dry[i] * (1 - reverb.mix() * 0.5) + out * reverb.mix() * 3.0);
			}
		}
	}

	static String describeCost(SoundRecipe recipe) {
		return String.format(Locale.ROOT, "%.1fM of %.0fM units", recipe.cost() / 1e6, SoundRecipe.MAX_COST / 1e6);
	}

	/** SplitMix64: tiny, fast, and identical on every JVM. */
	static final class SplitMix {
		private long state;

		SplitMix(long seed) {
			state = seed;
		}

		long nextLong() {
			long z = (state += 0x9E3779B97F4A7C15L);
			z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
			z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
			return z ^ (z >>> 31);
		}

		double nextDouble() {
			return (nextLong() >>> 11) * 0x1.0p-53;
		}
	}
}
