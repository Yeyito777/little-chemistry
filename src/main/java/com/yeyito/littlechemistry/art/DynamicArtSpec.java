package com.yeyito.littlechemistry.art;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The painting variants and banner patterns one content definition owns; they exist while it does. */
public record DynamicArtSpec(List<DynamicPaintingSpec> paintings, List<DynamicBannerPatternSpec> patterns) {
	public static final int MAX_PAINTINGS = 8;
	public static final int MAX_PATTERNS = 4;
	public static final DynamicArtSpec NONE = new DynamicArtSpec(List.of(), List.of());

	public DynamicArtSpec {
		paintings = paintings == null ? List.of() : List.copyOf(paintings);
		patterns = patterns == null ? List.of() : List.copyOf(patterns);
		if (paintings.size() > MAX_PAINTINGS) {
			throw new IllegalArgumentException("Content may define at most " + MAX_PAINTINGS + " paintings");
		}
		if (patterns.size() > MAX_PATTERNS) {
			throw new IllegalArgumentException("Content may define at most " + MAX_PATTERNS + " banner patterns");
		}
		Set<String> ids = new HashSet<>();
		for (DynamicPaintingSpec painting : paintings) {
			if (!ids.add(painting.id())) throw new IllegalArgumentException("Two paintings share the id '" + painting.id() + "'");
		}
		ids.clear();
		for (DynamicBannerPatternSpec pattern : patterns) {
			if (!ids.add(pattern.id())) throw new IllegalArgumentException("Two banner patterns share the id '" + pattern.id() + "'");
		}
	}

	static void requireId(String id, String what) {
		if (id == null || !id.matches("[a-z][a-z0-9_]{0,31}")) {
			throw new IllegalArgumentException(what + " id must match [a-z][a-z0-9_]{0,31}");
		}
	}

	public boolean isEmpty() {
		return paintings.isEmpty() && patterns.isEmpty();
	}

	public DynamicArtSpec withPainting(DynamicPaintingSpec painting) {
		List<DynamicPaintingSpec> next = new ArrayList<>(paintings);
		next.add(painting);
		return new DynamicArtSpec(next, patterns);
	}

	public DynamicArtSpec withPattern(DynamicBannerPatternSpec pattern) {
		List<DynamicBannerPatternSpec> next = new ArrayList<>(patterns);
		next.add(pattern);
		return new DynamicArtSpec(paintings, next);
	}

	/** Every painting and pattern bound to a carrier slot. */
	public boolean bound() {
		for (DynamicPaintingSpec painting : paintings) if (painting.slot() < 0) return false;
		for (DynamicBannerPatternSpec pattern : patterns) if (pattern.slot() < 0) return false;
		return true;
	}

	public DynamicArtSpec withSlots(List<Integer> paintingSlots, List<Integer> patternSlots) {
		List<DynamicPaintingSpec> nextPaintings = new ArrayList<>();
		for (int index = 0; index < paintings.size(); index++) {
			nextPaintings.add(paintings.get(index).withSlot(paintingSlots.get(index)));
		}
		List<DynamicBannerPatternSpec> nextPatterns = new ArrayList<>();
		for (int index = 0; index < patterns.size(); index++) {
			nextPatterns.add(patterns.get(index).withSlot(patternSlots.get(index)));
		}
		return new DynamicArtSpec(nextPaintings, nextPatterns);
	}

	/** Total texture pixels, counted against the definition's texture budget. */
	public int pixels() {
		int total = 0;
		for (DynamicPaintingSpec painting : paintings) total += painting.texture().width() * painting.texture().height();
		for (DynamicBannerPatternSpec pattern : patterns) {
			total += pattern.banner().width() * pattern.banner().height();
			if (pattern.shield() != null) total += pattern.shield().width() * pattern.shield().height();
		}
		return total;
	}
}
