package com.yeyito.littlechemistry.sound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A compact, deterministic description of a synthesized sound: voices (oscillators, wavetables, noise, FM) shaped by
 * envelopes, filters, and pitch/gain curves, optionally repeated or sequenced as notes, then mixed through echo and
 * reverb and normalized. Every client renders the same recipe to the same PCM, so only this text is synchronized.
 *
 * <p>Parsing is strict: unknown fields and out-of-range values are errors naming the exact path, so the generating
 * model gets a precise diagnostic. {@link #canonical()} is the normalized JSON (sorted keys) and {@link #hash()} its
 * SHA-256 together with the synthesis engine version.</p>
 */
public final class SoundRecipe {
	public static final int SAMPLE_RATE = 44_100;
	/** Bumped whenever rendering changes, so cached PCM keyed by {@link #hash()} is never stale. */
	public static final int ENGINE_VERSION = 1;
	public static final double MAX_SOUND_SECONDS = 30.0;
	public static final double MAX_MUSIC_SECONDS = 180.0;
	public static final int MAX_VOICES = 32;
	public static final int MAX_NOTES = 4096;
	public static final int MAX_INSTANCES = 8192;
	public static final int MAX_CURVE_POINTS = 256;
	public static final int MAX_HARMONICS = 32;
	public static final int MAX_RECIPE_CHARS = 131_072;
	/** Synthesis cost units (weighted voice-samples) a recipe may spend; about 1.5 s of one core. */
	public static final long MAX_COST = 160_000_000L;

	private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
	private static final Set<String> TOP_FIELDS = Set.of("duration", "loop", "seed", "peak", "voices", "echo", "reverb");

	public enum Wave {
		SINE, TRIANGLE, SAW, SQUARE, PULSE, HARMONICS, NOISE, PINK, BROWN, CRACKLE;

		boolean noise() {
			return this == NOISE || this == PINK || this == BROWN || this == CRACKLE;
		}
	}

	public enum FilterType { LOWPASS, HIGHPASS, BANDPASS, NOTCH }

	/** A value that is either constant or a piecewise-linear curve over a voice instance's local time (seconds). */
	public record Param(double constant, double[] times, double[] values) {
		static Param of(double value) {
			return new Param(value, null, null);
		}

		public boolean isCurve() {
			return times != null;
		}

		public double at(double t) {
			if (times == null) return constant;
			if (t <= times[0]) return values[0];
			int last = times.length - 1;
			if (t >= times[last]) return values[last];
			int low = 0;
			int high = last;
			while (high - low > 1) {
				int mid = (low + high) >>> 1;
				if (times[mid] <= t) low = mid; else high = mid;
			}
			double span = times[high] - times[low];
			double f = span <= 0 ? 1.0 : (t - times[low]) / span;
			return values[low] + (values[high] - values[low]) * f;
		}

		/** The time of the last curve point, or 0 for a constant. */
		public double end() {
			return times == null ? 0.0 : times[times.length - 1];
		}

		public double max() {
			if (times == null) return constant;
			double max = Double.NEGATIVE_INFINITY;
			for (double value : values) max = Math.max(max, value);
			return max;
		}
	}

	public record Lfo(double rate, double depth) {
	}

	public record Fm(double ratio, Param index, Wave wave) {
	}

	/** ADSR (seconds, sustain level) or, when {@code curve} is set, an explicit gain curve that ends the voice. */
	public record Envelope(double attack, double decay, double sustain, double release, Param curve) {
		static final Envelope DEFAULT = new Envelope(0.005, 0.0, 1.0, 0.03, null);

		/** Envelope gain at local time t for a gate of the given length. */
		public double at(double t, double gate) {
			if (curve != null) return curve.at(t);
			if (t < 0) return 0;
			double level;
			if (t < gate) {
				level = levelHeld(t);
			} else {
				double held = levelHeld(gate);
				if (release <= 0) return 0;
				double r = (t - gate) / release;
				if (r >= 1) return 0;
				level = held * (1 - r) * (1 - r);
			}
			return level;
		}

		private double levelHeld(double t) {
			if (t < attack) return attack <= 0 ? 1 : t / attack;
			double d = t - attack;
			if (d < decay) {
				double f = d / decay;
				return 1 + (sustain - 1) * (1 - (1 - f) * (1 - f));
			}
			return sustain;
		}

		/** How long after its start a voice with this envelope and gate stays audible. */
		public double span(double gate) {
			if (curve != null) return curve.end();
			// With no sustain the voice is silent once attack and decay finish, however long the gate.
			double held = sustain <= 0 ? Math.min(gate, attack + decay) : gate;
			return held + release;
		}
	}

	public record Filter(FilterType type, Param cutoff, double q) {
	}

	public record Repeat(double every, int count, double jitter, double pitchJitter, double gainJitter) {
		static final Repeat ONCE = new Repeat(0, 1, 0, 0, 0);
	}

	/** One note of a voice's sequence: start offset and gate in seconds, frequencies in Hz (a chord), velocity. */
	public record Note(double start, double gate, double[] frequencies, double velocity) {
	}

	public record Voice(Wave wave, double[] harmonics, Param width, Param freq, Param pitch, Lfo vibrato, Fm fm,
			Lfo tremolo, double at, double length, Envelope env, Param gain, Filter filter, double drive, Repeat repeat,
			List<Note> notes, double sequenceLength, boolean lengthGiven) {
		/**
		 * In a loop, a single voice that starts at 0 and spans the whole loop plays continuously across the seam: the
		 * synthesizer fits whole cycles of its frequency and LFOs into the loop and ignores its ADSR.
		 */
		public boolean isDrone(double duration) {
			return notes.isEmpty() && repeat.count() == 1 && at == 0 && length >= duration - 1e-9;
		}

		/** Seconds one instance stays audible from its start. */
		public double span() {
			if (notes.isEmpty()) return env.span(length);
			double end = 0;
			for (Note note : notes) end = Math.max(end, note.start() + env.span(note.gate()));
			return end;
		}

		double costWeight() {
			double weight = 1.0;
			if (wave == Wave.HARMONICS) weight += 0.35 * harmonics.length;
			if (wave.noise()) weight += 0.3;
			if (fm != null) weight += 1.2;
			if (filter != null) weight += 1.0;
			if (drive > 0) weight += 0.4;
			if (vibrato != null) weight += 0.3;
			if (tremolo != null) weight += 0.3;
			if (pitch.isCurve() || freq.isCurve() || gain.isCurve()) weight += 0.3;
			return weight;
		}
	}

	public record Echo(double delay, double feedback, double mix) {
	}

	public record Reverb(double room, double damp, double mix) {
	}

	private final double duration;
	private final boolean loop;
	private final long seed;
	private final double peak;
	private final List<Voice> voices;
	private final Echo echo;
	private final Reverb reverb;
	private final JsonObject canonical;
	private final String canonicalText;
	private final String hash;
	private final long cost;

	private SoundRecipe(double duration, boolean loop, long seed, double peak, List<Voice> voices, Echo echo,
			Reverb reverb, JsonObject canonical) {
		this.duration = duration;
		this.loop = loop;
		this.seed = seed;
		this.peak = peak;
		this.voices = List.copyOf(voices);
		this.echo = echo;
		this.reverb = reverb;
		this.canonical = canonical;
		this.canonicalText = COMPACT.toJson(canonical);
		this.hash = sha256("lcsound" + ENGINE_VERSION + "\n" + canonicalText);
		this.cost = estimateCost();
	}

	public double duration() { return duration; }
	public boolean loop() { return loop; }
	public long seed() { return seed; }
	public double peak() { return peak; }
	public List<Voice> voices() { return voices; }
	public Echo echo() { return echo; }
	public Reverb reverb() { return reverb; }
	/** Normalized recipe JSON with sorted keys; a deep copy. */
	public JsonObject canonical() { return canonical.deepCopy(); }
	public String canonicalText() { return canonicalText; }
	public String hash() { return hash; }
	public long cost() { return cost; }
	public int frames() { return (int) Math.round(duration * SAMPLE_RATE); }

	/** Number of voice instances (repeats times notes) the recipe plays. */
	public int instances() {
		int total = 0;
		for (Voice voice : voices) total += voice.repeat().count() * Math.max(1, voice.notes().size());
		return total;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof SoundRecipe recipe && recipe.canonicalText.equals(canonicalText);
	}

	@Override
	public int hashCode() {
		return canonicalText.hashCode();
	}

	@Override
	public String toString() {
		return canonicalText;
	}

	private long estimateCost() {
		double total = 0;
		for (Voice voice : voices) {
			double perInstance;
			if (voice.notes().isEmpty()) {
				perInstance = loop && voice.isDrone(duration) ? 2 * duration * SAMPLE_RATE
						: Math.min(voice.span(), duration) * SAMPLE_RATE;
			} else {
				perInstance = 0;
				for (Note note : voice.notes()) {
					perInstance += voice.env().span(note.gate()) * SAMPLE_RATE * Math.max(1, note.frequencies().length);
				}
			}
			total += perInstance * voice.repeat().count() * voice.costWeight();
		}
		double passes = loop ? 2 : 1;
		if (echo != null) total += passes * frames() * 0.5;
		if (reverb != null) total += passes * frames() * 4.0;
		total += frames() * 1.0;
		return (long) Math.min(Long.MAX_VALUE / 2, total);
	}

	// ------------------------------------------------------------------------------------------------------------
	// Parsing

	public static SoundRecipe parse(String json) {
		if (json == null || json.isBlank()) throw new IllegalArgumentException("Sound recipe is empty");
		if (json.length() > MAX_RECIPE_CHARS) {
			throw new IllegalArgumentException("Sound recipe is " + json.length() + " characters; the limit is "
					+ MAX_RECIPE_CHARS);
		}
		JsonElement element;
		try {
			element = JsonParser.parseString(json);
		} catch (RuntimeException malformed) {
			throw new IllegalArgumentException("Sound recipe is not valid JSON: " + malformed.getMessage());
		}
		if (!element.isJsonObject()) throw new IllegalArgumentException("Sound recipe must be a JSON object");
		return parse(element.getAsJsonObject(), Set.of());
	}

	/** Parses the synthesis fields of {@code object}; {@code ignored} names metadata fields owned by the caller. */
	public static SoundRecipe parse(JsonObject object, Set<String> ignored) {
		Reader reader = new Reader();
		for (String key : object.keySet()) {
			if (!TOP_FIELDS.contains(key) && !ignored.contains(key)) {
				throw new IllegalArgumentException("Unknown sound field '" + key + "' (known: "
						+ String.join(", ", sorted(TOP_FIELDS, ignored)) + ")");
			}
		}
		double duration = reader.number(object, "duration", "duration", Double.NaN, 0.02, MAX_MUSIC_SECONDS);
		if (Double.isNaN(duration)) throw new IllegalArgumentException("Sound field 'duration' (seconds) is required");
		boolean loop = reader.bool(object, "loop", false);
		long seed = (long) reader.number(object, "seed", "seed", 1, -1e15, 1e15);
		double peak = reader.number(object, "peak", "peak", 0.9, 0.05, 1.0);
		JsonElement voicesElement = object.get("voices");
		if (voicesElement == null || !voicesElement.isJsonArray() || voicesElement.getAsJsonArray().isEmpty()) {
			throw new IllegalArgumentException("Sound field 'voices' must be a non-empty array of voice objects");
		}
		JsonArray voicesArray = voicesElement.getAsJsonArray();
		if (voicesArray.size() > MAX_VOICES) {
			throw new IllegalArgumentException("A sound may have at most " + MAX_VOICES + " voices (has "
					+ voicesArray.size() + ")");
		}
		List<Voice> voices = new ArrayList<>();
		for (int index = 0; index < voicesArray.size(); index++) {
			JsonElement voice = voicesArray.get(index);
			String path = "voices[" + index + "]";
			if (!voice.isJsonObject()) throw new IllegalArgumentException(path + " must be an object");
			voices.add(reader.voice(voice.getAsJsonObject(), path, duration));
		}
		Echo echo = null;
		if (object.has("echo")) {
			JsonObject e = reader.object(object, "echo", "echo", Set.of("delay", "feedback", "mix"));
			echo = new Echo(reader.number(e, "delay", "echo.delay", 0.25, 0.01, 2.0),
					reader.number(e, "feedback", "echo.feedback", 0.35, 0.0, 0.95),
					reader.number(e, "mix", "echo.mix", 0.35, 0.0, 1.0));
		}
		Reverb reverb = null;
		if (object.has("reverb")) {
			JsonObject r = reader.object(object, "reverb", "reverb", Set.of("room", "damp", "mix"));
			reverb = new Reverb(reader.number(r, "room", "reverb.room", 0.5, 0.0, 1.0),
					reader.number(r, "damp", "reverb.damp", 0.5, 0.0, 1.0),
					reader.number(r, "mix", "reverb.mix", 0.25, 0.0, 1.0));
		}
		int instances = 0;
		for (Voice voice : voices) instances += voice.repeat().count() * Math.max(1, voice.notes().size());
		if (instances > MAX_INSTANCES) {
			throw new IllegalArgumentException("The sound plays " + instances + " voice instances (repeats x notes); "
					+ "the limit is " + MAX_INSTANCES);
		}
		JsonObject canonical = new JsonObject();
		for (String key : new java.util.TreeSet<>(object.keySet())) {
			if (TOP_FIELDS.contains(key)) canonical.add(key, canonicalize(object.get(key)));
		}
		SoundRecipe recipe = new SoundRecipe(duration, loop, seed, peak, voices, echo, reverb, canonical);
		if (recipe.cost() > MAX_COST) {
			throw new IllegalArgumentException(String.format(Locale.ROOT,
					"The sound costs %.0fM synthesis units; the limit is %.0fM. Shorten long voices, use fewer repeats, "
							+ "notes, harmonics, or FM/filters, or drop reverb.", recipe.cost() / 1e6, MAX_COST / 1e6));
		}
		return recipe;
	}

	private static List<String> sorted(Set<String> a, Set<String> b) {
		List<String> all = new ArrayList<>(new java.util.TreeSet<>(a));
		all.addAll(new java.util.TreeSet<>(b));
		return all;
	}

	static JsonElement canonicalize(JsonElement element) {
		if (element.isJsonObject()) {
			JsonObject sorted = new JsonObject();
			Map<String, JsonElement> entries = new TreeMap<>();
			for (var entry : element.getAsJsonObject().entrySet()) entries.put(entry.getKey(), entry.getValue());
			entries.forEach((key, value) -> sorted.add(key, canonicalize(value)));
			return sorted;
		}
		if (element.isJsonArray()) {
			JsonArray array = new JsonArray();
			for (JsonElement value : element.getAsJsonArray()) array.add(canonicalize(value));
			return array;
		}
		if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
			double value = element.getAsDouble();
			if (value == Math.rint(value) && Math.abs(value) < 1e15) return new JsonPrimitive((long) value);
			return new JsonPrimitive(value);
		}
		return element.deepCopy();
	}

	static String sha256(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	private static final class Reader {
		private static final Set<String> VOICE_FIELDS = Set.of("wave", "harmonics", "width", "freq", "pitch", "vibrato",
				"fm", "tremolo", "at", "length", "env", "gain", "filter", "drive", "repeat", "notes", "tempo", "legato",
				"transpose", "comment");

		Voice voice(JsonObject object, String path, double duration) {
			for (String key : object.keySet()) {
				if (!VOICE_FIELDS.contains(key)) {
					throw new IllegalArgumentException(path + ": unknown field '" + key + "' (known: "
							+ String.join(", ", new java.util.TreeSet<>(VOICE_FIELDS)) + ")");
				}
			}
			Wave wave = enumValue(Wave.class, string(object, "wave", path + ".wave", "sine"), path + ".wave");
			double[] harmonics = new double[0];
			if (wave == Wave.HARMONICS) {
				JsonElement h = object.get("harmonics");
				if (h == null || !h.isJsonArray() || h.getAsJsonArray().isEmpty()
						|| h.getAsJsonArray().size() > MAX_HARMONICS) {
					throw new IllegalArgumentException(path + ".harmonics must list 1-" + MAX_HARMONICS
							+ " partial amplitudes (index 0 = fundamental) for wave \"harmonics\"");
				}
				JsonArray array = h.getAsJsonArray();
				harmonics = new double[array.size()];
				for (int i = 0; i < array.size(); i++) {
					harmonics[i] = numberValue(array.get(i), path + ".harmonics[" + i + "]", -1.0, 1.0);
				}
			} else if (object.has("harmonics")) {
				throw new IllegalArgumentException(path + ".harmonics only applies to wave \"harmonics\"");
			}
			Param width = param(object, "width", path + ".width", 0.5, 0.01, 0.99);
			boolean hasNotes = object.has("notes");
			if (hasNotes && object.has("freq")) {
				throw new IllegalArgumentException(path + ": give either 'freq' or 'notes', not both");
			}
			if (!hasNotes && !wave.noise() && !object.has("freq")) {
				throw new IllegalArgumentException(path + ": a tonal voice needs 'freq' (Hz) or 'notes'");
			}
			Param freq = param(object, "freq", path + ".freq", wave == Wave.CRACKLE ? 40 : 440, wave == Wave.CRACKLE ? 0.1 : 10, 20_000);
			Param pitch = param(object, "pitch", path + ".pitch", 0, -48, 48);
			Lfo vibrato = null;
			if (object.has("vibrato")) {
				JsonObject v = object(object, "vibrato", path + ".vibrato", Set.of("rate", "depth"));
				vibrato = new Lfo(number(v, "rate", path + ".vibrato.rate", 5, 0, 40),
						number(v, "depth", path + ".vibrato.depth", 0.2, 0, 12));
			}
			Fm fm = null;
			if (object.has("fm")) {
				JsonObject f = object(object, "fm", path + ".fm", Set.of("ratio", "index", "wave"));
				Wave modulator = enumValue(Wave.class, string(f, "wave", path + ".fm.wave", "sine"), path + ".fm.wave");
				if (modulator != Wave.SINE && modulator != Wave.TRIANGLE && modulator != Wave.SAW
						&& modulator != Wave.SQUARE) {
					throw new IllegalArgumentException(path + ".fm.wave must be sine, triangle, saw, or square");
				}
				fm = new Fm(number(f, "ratio", path + ".fm.ratio", 1, 0.01, 32),
						param(f, "index", path + ".fm.index", 1, 0, 50), modulator);
			}
			Lfo tremolo = null;
			if (object.has("tremolo")) {
				JsonObject t = object(object, "tremolo", path + ".tremolo", Set.of("rate", "depth"));
				tremolo = new Lfo(number(t, "rate", path + ".tremolo.rate", 6, 0, 60),
						number(t, "depth", path + ".tremolo.depth", 0.5, 0, 1));
			}
			double at = number(object, "at", path + ".at", 0, 0, MAX_MUSIC_SECONDS);
			if (at >= duration) {
				throw new IllegalArgumentException(path + ".at (" + fmt(at) + " s) starts after the sound ends ("
						+ fmt(duration) + " s)");
			}
			double length = number(object, "length", path + ".length", Double.NaN, 0.001, MAX_MUSIC_SECONDS);
			if (hasNotes && object.has("length")) {
				throw new IllegalArgumentException(path + ": 'length' is set per note by 'notes'; use 'legato' instead");
			}
			Envelope env = Envelope.DEFAULT;
			if (object.has("env")) {
				JsonElement e = object.get("env");
				if (e.isJsonArray()) {
					Param curve = curve(e.getAsJsonArray(), path + ".env", 0, 4);
					env = new Envelope(0, 0, 1, 0, curve);
				} else {
					JsonObject o = object(object, "env", path + ".env", Set.of("attack", "decay", "sustain", "release"));
					env = new Envelope(number(o, "attack", path + ".env.attack", 0.005, 0, 30),
							number(o, "decay", path + ".env.decay", 0, 0, 30),
							number(o, "sustain", path + ".env.sustain", 1, 0, 1),
							number(o, "release", path + ".env.release", 0.03, 0, 30), null);
				}
			}
			Param gain = param(object, "gain", path + ".gain", 0.5, 0, 4);
			Filter filter = null;
			if (object.has("filter")) {
				JsonObject f = object(object, "filter", path + ".filter", Set.of("type", "cutoff", "q"));
				filter = new Filter(enumValue(FilterType.class, string(f, "type", path + ".filter.type", "lowpass"),
						path + ".filter.type"), param(f, "cutoff", path + ".filter.cutoff", 1000, 20, 20_000),
						number(f, "q", path + ".filter.q", 0.707, 0.1, 30));
			}
			double drive = number(object, "drive", path + ".drive", 0, 0, 1);
			Repeat repeat = Repeat.ONCE;
			if (object.has("repeat")) {
				JsonObject r = object(object, "repeat", path + ".repeat",
						Set.of("every", "count", "jitter", "pitchJitter", "gainJitter"));
				double every = number(r, "every", path + ".repeat.every", Double.NaN, 0.005, 60);
				if (Double.isNaN(every)) throw new IllegalArgumentException(path + ".repeat.every (seconds) is required");
				double count = number(r, "count", path + ".repeat.count", Double.NaN, 1, MAX_INSTANCES);
				if (Double.isNaN(count) || count != Math.rint(count)) {
					throw new IllegalArgumentException(path + ".repeat.count must be a whole number of plays (1-"
							+ MAX_INSTANCES + ")");
				}
				repeat = new Repeat(every, (int) count, number(r, "jitter", path + ".repeat.jitter", 0, 0, every),
						number(r, "pitchJitter", path + ".repeat.pitchJitter", 0, 0, 12),
						number(r, "gainJitter", path + ".repeat.gainJitter", 0, 0, 1));
			}
			boolean lengthGiven = !Double.isNaN(length);
			// Unset, a voice lasts to the end of the sound, or for one period when it repeats.
			if (!lengthGiven) length = repeat.count() > 1 ? repeat.every() : Math.max(0.001, duration - at);
			List<Note> notes = List.of();
			double sequenceLength = 0;
			if (hasNotes) {
				if (wave.noise()) {
					// Noise has no pitch, but a sequence still gives rhythm (snares, hats); the note names are ignored.
				}
				double tempo = number(object, "tempo", path + ".tempo", 120, 20, 400);
				double legato = number(object, "legato", path + ".legato", 0.9, 0.05, 1.0);
				double transpose = number(object, "transpose", path + ".transpose", 0, -48, 48);
				NoteSequence sequence = NoteSequence.parse(string(object, "notes", path + ".notes", ""),
						path + ".notes", tempo, legato, transpose);
				notes = sequence.notes();
				sequenceLength = sequence.length();
			} else if (object.has("tempo") || object.has("legato") || object.has("transpose")) {
				throw new IllegalArgumentException(path + ": 'tempo', 'legato', and 'transpose' need 'notes'");
			}
			return new Voice(wave, harmonics, width, freq, pitch, vibrato, fm, tremolo, at, length, env, gain, filter,
					drive, repeat, notes, sequenceLength, lengthGiven);
		}

		JsonObject object(JsonObject parent, String key, String path, Set<String> fields) {
			JsonElement element = parent.get(key);
			if (element == null || !element.isJsonObject()) throw new IllegalArgumentException(path + " must be an object");
			JsonObject object = element.getAsJsonObject();
			for (String field : object.keySet()) {
				if (!fields.contains(field)) {
					throw new IllegalArgumentException(path + ": unknown field '" + field + "' (known: "
							+ String.join(", ", new java.util.TreeSet<>(fields)) + ")");
				}
			}
			return object;
		}

		boolean bool(JsonObject object, String key, boolean fallback) {
			JsonElement element = object.get(key);
			if (element == null) return fallback;
			if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
				throw new IllegalArgumentException("Sound field '" + key + "' must be true or false");
			}
			return element.getAsBoolean();
		}

		String string(JsonObject object, String key, String path, String fallback) {
			JsonElement element = object.get(key);
			if (element == null) return fallback;
			if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException(path + " must be a string");
			}
			return element.getAsString();
		}

		double number(JsonObject object, String key, String path, double fallback, double min, double max) {
			JsonElement element = object.get(key);
			if (element == null) return fallback;
			return numberValue(element, path, min, max);
		}

		double numberValue(JsonElement element, String path, double min, double max) {
			if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
				throw new IllegalArgumentException(path + " must be a number");
			}
			double value = element.getAsDouble();
			if (!Double.isFinite(value) || value < min || value > max) {
				throw new IllegalArgumentException(path + " is " + fmt(value) + "; it must be between " + fmt(min)
						+ " and " + fmt(max));
			}
			return value;
		}

		Param param(JsonObject object, String key, String path, double fallback, double min, double max) {
			JsonElement element = object.get(key);
			if (element == null) return Param.of(fallback);
			if (element.isJsonArray()) return curve(element.getAsJsonArray(), path, min, max);
			return Param.of(numberValue(element, path, min, max));
		}

		Param curve(JsonArray array, String path, double min, double max) {
			if (array.isEmpty() || array.size() > MAX_CURVE_POINTS) {
				throw new IllegalArgumentException(path + " curve must have 1-" + MAX_CURVE_POINTS
						+ " [seconds, value] points");
			}
			double[] times = new double[array.size()];
			double[] values = new double[array.size()];
			for (int i = 0; i < array.size(); i++) {
				JsonElement point = array.get(i);
				if (!point.isJsonArray() || point.getAsJsonArray().size() != 2) {
					throw new IllegalArgumentException(path + "[" + i + "] must be a [seconds, value] pair");
				}
				times[i] = numberValue(point.getAsJsonArray().get(0), path + "[" + i + "][0] (time)", 0,
						MAX_MUSIC_SECONDS);
				values[i] = numberValue(point.getAsJsonArray().get(1), path + "[" + i + "][1]", min, max);
				if (i > 0 && times[i] < times[i - 1]) {
					throw new IllegalArgumentException(path + " curve times must not decrease (point " + i + ")");
				}
			}
			return new Param(values[0], times, values);
		}

		<E extends Enum<E>> E enumValue(Class<E> type, String value, String path) {
			for (E constant : type.getEnumConstants()) {
				if (constant.name().equalsIgnoreCase(value)) return constant;
			}
			Set<String> names = new LinkedHashSet<>();
			for (E constant : type.getEnumConstants()) names.add(constant.name().toLowerCase(Locale.ROOT));
			throw new IllegalArgumentException(path + " is \"" + value + "\"; use one of " + String.join(", ", names));
		}
	}

	static String fmt(double value) {
		if (value == Math.rint(value) && Math.abs(value) < 1e12) return Long.toString((long) value);
		return String.format(Locale.ROOT, "%.4g", value);
	}
}
