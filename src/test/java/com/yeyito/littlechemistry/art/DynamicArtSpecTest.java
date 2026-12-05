package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicIconSizes;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicArtSpecTest {
	@org.junit.jupiter.api.BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void paintingsTakeSixteenOrThirtyTwoPixelsPerBlockUpToFourByFour() {
		assertEquals(16, DynamicPaintingSpec.of("a", "A", 2, 1, ArtFixtures.landscape(32, 16)).pixelsPerBlock());
		assertEquals(32, DynamicPaintingSpec.of("b", "B", 4, 4, ArtFixtures.landscape(128, 128)).pixelsPerBlock());
		assertThrows(IllegalArgumentException.class, () -> DynamicPaintingSpec.of("c", "C", 2, 1, ArtFixtures.landscape(32, 32)));
		assertThrows(IllegalArgumentException.class, () -> DynamicPaintingSpec.of("d", "D", 5, 1, ArtFixtures.landscape(80, 16)));
		assertThrows(IllegalArgumentException.class, () -> DynamicPaintingSpec.of("e", "E", 1, 1, ArtFixtures.landscape(24, 24)));
		assertThrows(IllegalArgumentException.class, () -> DynamicPaintingSpec.of("f", "", 1, 1, ArtFixtures.landscape(16, 16)));
	}

	@Test
	void paintingsMustBeOpaque() {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> DynamicPaintingSpec.of("glass", "Glass", 1, 1, ArtFixtures.filled(16, 16, 0x80FFFFFF)));
		assertTrue(error.getMessage().contains("opaque"));
	}

	@Test
	void patternFacesAreBannerAndShieldSizedAtOneOrTwoTimes() {
		DynamicBannerPatternSpec pattern = DynamicBannerPatternSpec.of("d", "Dragon", ArtFixtures.mask(40, 80))
				.withShield(ArtFixtures.mask(12, 22));
		assertEquals(-1, pattern.slot());
		assertThrows(IllegalArgumentException.class, () -> DynamicBannerPatternSpec.of("x", "X", ArtFixtures.mask(20, 20)));
		assertThrows(IllegalArgumentException.class,
				() -> DynamicBannerPatternSpec.of("x", "X", ArtFixtures.mask(20, 40)).withShield(ArtFixtures.mask(20, 40)));
	}

	@Test
	void slotsBindInOrderAndBoundRequiresAll() {
		DynamicArtSpec art = DynamicArtSpec.NONE
				.withPainting(DynamicPaintingSpec.of("one", "One", 1, 1, ArtFixtures.landscape(16, 16)))
				.withPainting(DynamicPaintingSpec.of("two", "Two", 1, 1, ArtFixtures.landscape(16, 16)))
				.withPattern(DynamicBannerPatternSpec.of("p", "P", ArtFixtures.mask(20, 40)));
		assertFalse(art.bound());
		DynamicArtSpec bound = art.withSlots(List.of(5, 9), List.of(3));
		assertTrue(bound.bound());
		assertEquals(9, bound.paintings().get(1).slot());
		assertEquals(3, bound.patterns().getFirst().slot());
		assertThrows(IllegalArgumentException.class, () -> art.withPainting(DynamicPaintingSpec.of("one", "Again", 1, 1,
				ArtFixtures.landscape(16, 16))));
	}

	@Test
	void jsonRoundTripKeepsEverything() {
		DynamicArtSpec art = new DynamicArtSpec(
				List.of(DynamicPaintingSpec.of("vale", "Starry Vale", 2, 2, ArtFixtures.landscape(64, 64)).by("Opus")
						.notPlaceable().withSlot(7)),
				List.of(DynamicBannerPatternSpec.of("wyrm", "Wyrm", ArtFixtures.mask(20, 40))
						.withShield(ArtFixtures.mask(24, 44)).withSlot(2)));
		DynamicArtSpec decoded = DynamicArtJson.decode(DynamicArtJson.encode(art));
		assertEquals(art, decoded);
	}

	@Test
	void iconSizes() {
		assertTrue(DynamicIconSizes.isIconSize(32, 32));
		assertFalse(DynamicIconSizes.isIconSize(32, 16));
		assertFalse(DynamicIconSizes.isIconSize(128, 128));
		assertEquals(64, DynamicIconSizes.sideOf(new boolean[4096]));
		assertEquals(0, DynamicIconSizes.sideOf(new boolean[100]));
		DynamicIconSizes.require(ArtFixtures.landscape(64, 64));
		assertThrows(IllegalArgumentException.class, () -> DynamicIconSizes.require(ArtFixtures.landscape(24, 24)));
	}

	@Test
	void carrierSlotsParseFromAssetIds() {
		assertEquals(17, DynamicArt.carrierSlot(net.minecraft.resources.Identifier.parse("little_chemistry:art_17"),
				DynamicArt.PAINTING_PREFIX, DynamicPaintingSpec.SLOTS));
		assertEquals(-1, DynamicArt.carrierSlot(net.minecraft.resources.Identifier.parse("little_chemistry:art_128"),
				DynamicArt.PAINTING_PREFIX, DynamicPaintingSpec.SLOTS));
		assertEquals(-1, DynamicArt.carrierSlot(net.minecraft.resources.Identifier.parse("minecraft:art_1"),
				DynamicArt.PAINTING_PREFIX, DynamicPaintingSpec.SLOTS));
		assertEquals(-1, DynamicArt.carrierSlot(net.minecraft.resources.Identifier.parse("little_chemistry:art_x"),
				DynamicArt.PAINTING_PREFIX, DynamicPaintingSpec.SLOTS));
		assertEquals(63, DynamicArt.patternSlot(net.minecraft.resources.Identifier.parse("little_chemistry:pattern_63")));
	}

	@Test
	void textureIsReconstructibleFromItsJson() {
		DynamicTextureSpec texture = ArtFixtures.landscape(32, 32);
		DynamicPaintingSpec painting = DynamicPaintingSpec.of("p", "P", 1, 1, texture).withSlot(0);
		DynamicArtSpec decoded = DynamicArtJson.decode(DynamicArtJson.encode(new DynamicArtSpec(List.of(painting), List.of())));
		assertEquals(java.util.Arrays.toString(texture.argb()),
				java.util.Arrays.toString(decoded.paintings().getFirst().texture().argb()));
		assertNull(decoded.paintings().getFirst().author().isEmpty() ? null : "author");
	}
}
