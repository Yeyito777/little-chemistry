package com.yeyito.littlechemistry.ai.judge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.crafting.judge.Judgement;

import java.io.IOException;

/** Reads the model's answer: the first JSON object in its text, as a {@link Judgement}. */
public final class JudgeAnswers {
	private JudgeAnswers() {
	}

	public static Judgement parse(String text) throws IOException {
		if (text == null) throw new IOException("The judge gave no answer");
		int start = text.indexOf('{');
		int end = text.lastIndexOf('}');
		if (start < 0 || end <= start) throw new IOException("The judge's answer had no JSON object: " + clip(text));
		JsonElement parsed;
		try {
			parsed = JsonParser.parseString(text.substring(start, end + 1));
		} catch (RuntimeException invalid) {
			throw new IOException("The judge's answer was not valid JSON: " + clip(text), invalid);
		}
		if (!(parsed instanceof JsonObject object)) throw new IOException("The judge's answer was not an object");
		try {
			return Judgement.fromJson(object);
		} catch (IllegalArgumentException invalid) {
			throw new IOException("The judge's answer was incomplete: " + invalid.getMessage(), invalid);
		}
	}

	private static String clip(String text) {
		String line = text.replaceAll("\\s+", " ").strip();
		return line.length() <= 200 ? line : line.substring(0, 200) + "…";
	}
}
