package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/art.md}: higher-resolution icons, invented paintings, and banner patterns. */
final class ArtContract {
	static final String PATH = "reference/contracts/art.md";

	private static final String TEXT = """
			# Optional 2D art contract

			## Higher-resolution icons
			Any flat icon (item, armor icon, spawner, every `itemVisuals` state) may be 16x16, 32x32, or 64x64. All sizes fill
			the same slot, hand, item frame, and tooltip box, so 32x32 doubles the detail without changing the item's size;
			a world mixes sizes freely. Use 32 or 64 only when the concept has detail 16x16 cannot hold (a cut gem's facets,
			an engraved coin, a circuit board) and draw it as pixel art at that size: one-pixel outlines, facets, highlights.
			`verify` rejects an icon that is just a 16x16 drawing upscaled. Held models keep their 0..16 icon space.

			## Paintings
			An item whose concept is a painting (or a set) places invented painting variants on walls:
			```java
			builder.painting(DynamicPaintingSpec.of("harbor_dusk", "Harbor at Dusk", 2, 1,
			        DynamicTextureSpec.fromPng("textures/<id>/harbor.png")).by("A. Lantern"));
			```
			- Size 1-4 blocks wide and tall; the PNG is exactly 16 or 32 pixels per block (a 2x1 painting is 32x16 or 64x32).
			  Opaque, edge to edge: a painting is the canvas itself (vanilla paintings carry their frame in the pixels).
			- Title (shown yellow in the tooltip) up to 48 characters, optional author (grey). Ids are world-wide.
			- Up to 8 per item; using the item on a wall places the largest that fits (a random one among equals), like a
			  painting. Breaking it gives the item back. Placeable paintings also join vanilla's pool, so a plain painting
			  may hang one; `.notPlaceable()` keeps it to its own item.
			- Paint real pixel art: a composition with a focal point, a light direction, 3-5 shades per hue, and contrast
			  that reads from across a room. Vanilla paintings (16 px per block) are a good reference: `painting/` entries
			  in `reference/vanilla/TEXTURES.txt`, and vanilla banner masks under `entity/banner/`. `verify` checks palette size, contrast, and flat fill.

			## Banner patterns
			An item can be a banner pattern item: in the loom with a banner and a dye it offers its patterns, and the layers
			it adds copy onto shields like vanilla's.
			```java
			builder.bannerPattern(DynamicBannerPatternSpec.of("coiled_dragon", "Coiled Dragon",
			        DynamicTextureSpec.fromPng("textures/<id>/dragon.png")));          // 20x40 or 40x80
			```
			- The PNG is the banner's face (20x40, or 40x80 for twice the detail), top of the flag at the top, as a dye
			  mask: white where the dye goes, greys to shade it darker, transparent elsewhere. The loom colours it.
			  Leave base colour around the motif. Up to 4 per item; the name reads "<Colour> <name>" in tooltips.
			- The shield's face is 12x22 (24x44); it is derived from the banner face unless you draw it:
			  `.withShield(DynamicTextureSpec.fromPng("textures/<id>/dragon_shield.png"))`. Draw it when a tall motif
			  would lose its point when squeezed onto the shield.
			- Pattern items are usually maxStack 1 and need no behavior. `verify` rejects coloured, speckled, nearly empty,
			  or nearly full masks.

			`preview` writes `painting_<id>.png` (enlarged, and hung on a wall at in-game proportions) and
			`pattern_<id>.png` (the mask, dyed on banners of five colour pairs, on shields, and layered over a stripe).
			One result's paintings and patterns share a 65,536-pixel budget.
			""";

	private ArtContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT);
	}
}
