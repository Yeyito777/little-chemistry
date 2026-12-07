package com.yeyito.littlechemistry.sound;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The tiny melody format of a voice's {@code notes}: whitespace-separated tokens {@code PITCH[:BEATS][@VELOCITY]}.
 * PITCH is a note name with octave ({@code C4} is middle C, {@code F#5}, {@code Bb3}), several joined by {@code +} for a
 * chord ({@code C4+E4+G4}), or {@code r} for a rest. BEATS is a number or fraction ({@code 0.5}, {@code 1/3}; default
 * 1) of quarter notes at the voice's tempo. VELOCITY scales the note's gain (0-1, default 1). {@code |} marks bars and
 * is ignored.
 */
record NoteSequence(List<SoundRecipe.Note> notes, double length) {
	static NoteSequence parse(String text, String path, double tempo, double legato, double transpose) {
		String[] tokens = text.trim().isEmpty() ? new String[0] : text.trim().split("\\s+");
		double beatSeconds = 60.0 / tempo;
		List<SoundRecipe.Note> notes = new ArrayList<>();
		double time = 0;
		int tokenIndex = 0;
		for (String raw : tokens) {
			tokenIndex++;
			if (raw.equals("|")) continue;
			String token = raw;
			double velocity = 1.0;
			int at = token.indexOf('@');
			if (at >= 0) {
				velocity = number(token.substring(at + 1), path, raw, tokenIndex);
				if (velocity < 0 || velocity > 1) {
					throw new IllegalArgumentException(path + " token " + tokenIndex + " '" + raw
							+ "': velocity must be between 0 and 1");
				}
				token = token.substring(0, at);
			}
			double beats = 1.0;
			int colon = token.indexOf(':');
			if (colon >= 0) {
				beats = number(token.substring(colon + 1), path, raw, tokenIndex);
				if (beats <= 0 || beats > 64) {
					throw new IllegalArgumentException(path + " token " + tokenIndex + " '" + raw
							+ "': beats must be in (0, 64]");
				}
				token = token.substring(0, colon);
			}
			double seconds = beats * beatSeconds;
			if (!token.equalsIgnoreCase("r")) {
				String[] parts = token.split("\\+");
				double[] frequencies = new double[parts.length];
				if (parts.length > 8) {
					throw new IllegalArgumentException(path + " token " + tokenIndex + " '" + raw
							+ "': a chord may have at most 8 notes");
				}
				for (int i = 0; i < parts.length; i++) {
					frequencies[i] = frequency(parts[i], transpose, path, raw, tokenIndex);
				}
				notes.add(new SoundRecipe.Note(time, Math.max(0.001, seconds * legato), frequencies, velocity));
				if (notes.size() > SoundRecipe.MAX_NOTES) {
					throw new IllegalArgumentException(path + " has more than " + SoundRecipe.MAX_NOTES + " notes");
				}
			}
			time += seconds;
		}
		if (notes.isEmpty()) throw new IllegalArgumentException(path + " contains no notes");
		return new NoteSequence(List.copyOf(notes), time);
	}

	private static double number(String text, String path, String raw, int index) {
		try {
			int slash = text.indexOf('/');
			if (slash >= 0) {
				return Double.parseDouble(text.substring(0, slash)) / Double.parseDouble(text.substring(slash + 1));
			}
			return Double.parseDouble(text);
		} catch (NumberFormatException invalid) {
			throw new IllegalArgumentException(path + " token " + index + " '" + raw + "': '" + text
					+ "' is not a number");
		}
	}

	/** Equal-tempered frequency of a note name such as C4, F#5, Bb3 (A4 = 440 Hz). */
	static double frequency(String name, double transpose, String path, String raw, int index) {
		String n = name.trim();
		if (n.length() < 2) throw bad(path, raw, index, name);
		int semitone = switch (Character.toUpperCase(n.charAt(0))) {
			case 'C' -> 0;
			case 'D' -> 2;
			case 'E' -> 4;
			case 'F' -> 5;
			case 'G' -> 7;
			case 'A' -> 9;
			case 'B' -> 11;
			default -> throw bad(path, raw, index, name);
		};
		int cursor = 1;
		while (cursor < n.length() && (n.charAt(cursor) == '#' || n.charAt(cursor) == 'b')) {
			semitone += n.charAt(cursor) == '#' ? 1 : -1;
			cursor++;
		}
		int octave;
		try {
			octave = Integer.parseInt(n.substring(cursor));
		} catch (NumberFormatException invalid) {
			throw bad(path, raw, index, name);
		}
		if (octave < 0 || octave > 9) throw bad(path, raw, index, name);
		double midi = 12 * (octave + 1) + semitone + transpose;
		double frequency = 440.0 * Math.pow(2.0, (midi - 69) / 12.0);
		if (frequency < 10 || frequency > 20_000) {
			throw new IllegalArgumentException(path + " token " + index + " '" + raw + "': " + name
					+ " is outside 10-20000 Hz");
		}
		return frequency;
	}

	private static IllegalArgumentException bad(String path, String raw, int index, String name) {
		return new IllegalArgumentException(path + " token " + index + " '" + raw + "': '" + name
				+ "' is not a note; use a letter A-G, optional # or b, and an octave 0-9 (C4 = middle C), or r for rest");
	}

	static String noteName(double frequency) {
		if (!(frequency > 0)) return "-";
		double midi = 69 + 12 * Math.log(frequency / 440.0) / Math.log(2);
		int rounded = (int) Math.round(midi);
		String[] names = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
		int cents = (int) Math.round((midi - rounded) * 100);
		String base = names[Math.floorMod(rounded, 12)] + (Math.floorDiv(rounded, 12) - 1);
		return Math.abs(cents) <= 15 ? base : base + String.format(Locale.ROOT, "%+dc", cents);
	}
}
