package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Lets generation {@code verify} report every cheap, independent definition problem at once instead of one per call
 * (jet_water_bomber failed verify seven times on seven different limits). A check that is safe to continue past calls
 * {@link #report}: inside {@link #collect} it is recorded and construction goes on; anywhere else (loading a world,
 * decoding a catalog) it throws exactly as before.
 */
public final class ValidationProblems {
	private static final ThreadLocal<List<String>> COLLECTED = new ThreadLocal<>();

	private ValidationProblems() {
	}

	public static void report(String message) {
		List<String> collected = COLLECTED.get();
		if (collected == null) throw new IllegalArgumentException(message);
		if (!collected.contains(message)) collected.add(message);
	}

	/** Runs {@code work} recording reported problems; a thrown failure ends it and is returned with the rest. */
	public static <T> Outcome<T> collect(Callable<T> work) {
		List<String> previous = COLLECTED.get();
		List<String> collected = new ArrayList<>();
		COLLECTED.set(collected);
		try {
			return new Outcome<>(work.call(), List.copyOf(collected), null);
		} catch (Exception failure) {
			return new Outcome<>(null, List.copyOf(collected), failure);
		} finally {
			if (previous == null) COLLECTED.remove();
			else COLLECTED.set(previous);
		}
	}

	public record Outcome<T>(T value, List<String> problems, Exception failure) {
	}
}
