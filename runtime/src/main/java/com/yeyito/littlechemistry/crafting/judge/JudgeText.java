package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.text.Normalizer;
import java.util.Locale;

/** Text rules of the judge: player requests are data, and every string the model returns is cleaned and capped. */
public final class JudgeText {
	/** Longest request a player may type. */
	public static final int MAX_REQUEST = 120;

	private JudgeText() {
	}

	/** A player's request as the judge sees it: printable, single spaced, at most {@link #MAX_REQUEST} characters. */
	public static String request(String raw) {
		return line(raw, MAX_REQUEST);
	}

	/**
	 * The identity of a request for persisted judgements: case, accents, punctuation and spacing do not matter, so
	 * "Coke!", "coke" and "  COKE " are one request.
	 */
	public static String requestKey(String raw) {
		String text = Normalizer.normalize(request(raw), Normalizer.Form.NFKD).replaceAll("\\p{M}+", "")
				.toLowerCase(Locale.ROOT);
		return text.replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
	}

	/** One printable line, single spaced, cut at {@code max} characters (at a word when possible). */
	public static String line(String raw, int max) {
		if (raw == null) return "";
		StringBuilder clean = new StringBuilder(Math.min(raw.length(), max * 2));
		raw.codePoints().forEach(point -> {
			if (Character.isISOControl(point) || Character.getType(point) == Character.FORMAT
					|| Character.getType(point) == Character.PRIVATE_USE) clean.append(' ');
			else clean.appendCodePoint(point);
		});
		String text = clean.toString().replaceAll("\\s+", " ").strip();
		if (text.length() <= max) return text;
		int cut = text.lastIndexOf(' ', max);
		return (cut > max / 2 ? text.substring(0, cut) : text.substring(0, max)).strip();
	}

	/** A short title: letters, digits, spaces and a few joiners only. */
	public static String label(String raw, int max) {
		String text = line(raw, max * 2).replaceAll("[^\\p{L}\\p{N} '&.+-]", " ").replaceAll("\\s+", " ").strip();
		return line(text, max);
	}

	/** The goal id for a name: "Time Stop Resonator" -> {@code time_stop_resonator}. */
	public static String goalId(String name) {
		String key = requestKey(name).replace(' ', '_');
		return key.length() <= 64 ? key : key.substring(0, 64);
	}

	static String string(JsonObject json, String field) {
		if (json == null) return null;
		JsonElement value = json.get(field);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}

	static int integer(JsonObject json, String field, int fallback) {
		if (json == null) return fallback;
		JsonElement value = json.get(field);
		try {
			return value != null && value.isJsonPrimitive() ? value.getAsInt() : fallback;
		} catch (RuntimeException invalid) {
			return fallback;
		}
	}
}
