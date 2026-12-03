package com.yeyito.littlechemistry.space;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What the ending's credits say: the mod, its author, and this world's inventions with who discovered them. */
public final class SpaceCredits {
	public static final int MAX_INVENTIONS = 40;

	/** One invented content in the credits; {@code inventor} is null when the world did not record who discovered it. */
	public record Invention(String name, String inventor) {
	}

	/** An invention as stored in the world: rarity ordinal (higher is rarer) and discovery time (0 when unknown). */
	public record Candidate(String name, int rarity, String inventor, long discoveredAt) {
	}

	public enum Style { TITLE, SUBTITLE, HEADER, NAME, INVENTOR, NOTE, GAP }

	public record Line(Style style, String text) {
	}

	private SpaceCredits() {
	}

	/**
	 * Chooses which inventions to credit: those with a known discoverer first, in the order they were discovered, then
	 * the rarest of the rest, up to {@link #MAX_INVENTIONS}.
	 */
	public static List<Invention> select(List<Candidate> candidates) {
		List<Candidate> known = new ArrayList<>();
		List<Candidate> unknown = new ArrayList<>();
		for (Candidate candidate : candidates) {
			if (candidate.name() == null || candidate.name().isBlank()) continue;
			(candidate.inventor() != null && !candidate.inventor().isBlank() ? known : unknown).add(candidate);
		}
		known.sort(Comparator.comparingLong(Candidate::discoveredAt).thenComparing(Candidate::name));
		unknown.sort(Comparator.comparingInt(Candidate::rarity).reversed().thenComparing(Candidate::name));
		List<Invention> chosen = new ArrayList<>();
		for (Candidate candidate : known) {
			if (chosen.size() >= MAX_INVENTIONS) break;
			chosen.add(new Invention(candidate.name(), candidate.inventor()));
		}
		for (Candidate candidate : unknown) {
			if (chosen.size() >= MAX_INVENTIONS) break;
			chosen.add(new Invention(candidate.name(), null));
		}
		return chosen;
	}

	/** The rolling credits, top to bottom. {@code totalInventions} may exceed the list when some were left out. */
	public static List<Line> lines(List<Invention> inventions, int totalInventions) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Line(Style.TITLE, "Little Chemistry"));
		lines.add(new Line(Style.SUBTITLE, "by Yeyito"));
		if (!inventions.isEmpty()) {
			lines.add(new Line(Style.GAP, ""));
			lines.add(new Line(Style.HEADER, "Inventions by the players of this world"));
			lines.add(new Line(Style.GAP, ""));
			for (Invention invention : inventions) {
				lines.add(new Line(Style.NAME, invention.name()));
				if (invention.inventor() != null) lines.add(new Line(Style.INVENTOR, invention.inventor()));
			}
			int more = totalInventions - inventions.size();
			if (more > 0) {
				lines.add(new Line(Style.GAP, ""));
				lines.add(new Line(Style.NOTE, "and " + more + " more"));
			}
		}
		return lines;
	}
}
