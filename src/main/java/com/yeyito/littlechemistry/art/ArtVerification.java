package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The {@code verify} checks of a result's paintings and banner patterns; every problem is reported at once. */
public final class ArtVerification {
	private ArtVerification() {
	}

	/**
	 * @param ownName the result's content name (a regeneration of the same content may reuse its own ids)
	 * @param catalog the world's committed definitions
	 */
	public static void validate(GeneratedContentSpec generated, String ownName, Collection<DynamicContentDefinition> catalog) {
		validateArt(generated.art(), ownName, catalog);
	}

	public static void validateArt(DynamicArtSpec art, String ownName, Collection<DynamicContentDefinition> catalog) {
		if (art == null || art.isEmpty()) return;
		List<String> problems = new ArrayList<>();
		for (DynamicPaintingSpec painting : art.paintings()) problems.addAll(ArtChecks.paintingProblems(painting));
		for (DynamicBannerPatternSpec pattern : art.patterns()) problems.addAll(ArtChecks.patternProblems(pattern));
		if (art.pixels() > ArtChecks.MAX_ART_PIXELS) {
			problems.add("Paintings and banner patterns use " + art.pixels() + " pixels; one result may use at most "
					+ ArtChecks.MAX_ART_PIXELS + " (four 4x4 paintings at 32 px per block)");
		}
		List<DynamicContentDefinition> others = new ArrayList<>();
		for (DynamicContentDefinition definition : catalog) if (!definition.name().equals(ownName)) others.add(definition);
		for (DynamicContentDefinition definition : others) {
			if (definition.art() == null) continue;
			for (DynamicPaintingSpec painting : art.paintings()) {
				for (DynamicPaintingSpec existing : definition.art().paintings()) {
					if (existing.id().equals(painting.id())) {
						problems.add("Painting id '" + painting.id() + "' already belongs to " + definition.name()
								+ "; ids are world-wide, pick another");
					}
				}
			}
			for (DynamicBannerPatternSpec pattern : art.patterns()) {
				for (DynamicBannerPatternSpec existing : definition.art().patterns()) {
					if (existing.id().equals(pattern.id())) {
						problems.add("Banner pattern id '" + pattern.id() + "' already belongs to " + definition.name()
								+ "; ids are world-wide, pick another");
					}
				}
			}
		}
		int freePaintings = DynamicArtSlots.free(others, DynamicArtSlots.Pool.PAINTING);
		if (art.paintings().size() > freePaintings) {
			problems.add("This world has only " + freePaintings + " free painting carriers of " + DynamicPaintingSpec.SLOTS);
		}
		int freePatterns = DynamicArtSlots.free(others, DynamicArtSlots.Pool.PATTERN);
		if (art.patterns().size() > freePatterns) {
			problems.add("This world has only " + freePatterns + " free banner pattern carriers of "
					+ DynamicBannerPatternSpec.SLOTS);
		}
		if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
	}
}
