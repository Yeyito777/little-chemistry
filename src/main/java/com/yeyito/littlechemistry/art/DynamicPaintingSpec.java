package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;

/**
 * An AI-painted painting variant: {@code width} x {@code height} blocks (1..4 each) of opaque pixel art at 16 or 32
 * pixels per block, so the texture is exactly {@code width * ppb} by {@code height * ppb} pixels. Committing binds it to
 * one of the {@link #SLOTS} datapack painting-variant carriers ({@code little_chemistry:art_<n>}), which then behaves as
 * a vanilla variant everywhere: entity sync, saves, the {@code painting/variant} component, the tooltip's title and
 * author, and (when {@code placeable}) the random pick of a plain painting placed on a wall.
 *
 * @param slot the carrier slot, or -1 before the definition is committed
 */
public record DynamicPaintingSpec(String id, String title, String author, int width, int height,
		DynamicTextureSpec texture, boolean placeable, int slot) {
	public static final int SLOTS = 128;
	public static final int MAX_BLOCKS = 4;
	public static final int MAX_TITLE = 48;

	public DynamicPaintingSpec {
		DynamicArtSpec.requireId(id, "Painting");
		title = title == null ? "" : title.strip();
		author = author == null ? "" : author.strip();
		if (title.isEmpty() || title.length() > MAX_TITLE) {
			throw new IllegalArgumentException("Painting '" + id + "' needs a title of 1-" + MAX_TITLE + " characters");
		}
		if (author.length() > MAX_TITLE) {
			throw new IllegalArgumentException("Painting '" + id + "' author is longer than " + MAX_TITLE + " characters");
		}
		if (width < 1 || width > MAX_BLOCKS || height < 1 || height > MAX_BLOCKS) {
			throw new IllegalArgumentException("Painting '" + id + "' must be 1-4 blocks wide and 1-4 blocks tall, not "
					+ width + "x" + height);
		}
		if (texture == null) throw new IllegalArgumentException("Painting '" + id + "' needs its texture");
		int ppb = texture.width() / width;
		if ((ppb != 16 && ppb != 32) || texture.width() != width * ppb || texture.height() != height * ppb) {
			throw new IllegalArgumentException("Painting '" + id + "' is " + width + "x" + height + " blocks, so its "
					+ "texture must be " + width * 16 + "x" + height * 16 + " (16 px per block) or " + width * 32 + "x"
					+ height * 32 + " (32 px per block), not " + texture.width() + "x" + texture.height());
		}
		try {
			texture.requireOpaque();
		} catch (IllegalArgumentException transparent) {
			throw new IllegalArgumentException("Painting '" + id + "' must be fully opaque (a painting is canvas, edge to edge)");
		}
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Painting carrier slot is out of range");
	}

	/** A placeable painting with no author line; {@link #by} and {@link #notPlaceable} refine it. */
	public static DynamicPaintingSpec of(String id, String title, int widthBlocks, int heightBlocks,
			DynamicTextureSpec texture) {
		return new DynamicPaintingSpec(id, title, "", widthBlocks, heightBlocks, texture, true, -1);
	}

	/** The author line the tooltip shows under the title. */
	public DynamicPaintingSpec by(String author) {
		return new DynamicPaintingSpec(id, title, author, width, height, texture, placeable, slot);
	}

	/** Keeps it out of the random pick when a plain painting is placed (only its own item places it). */
	public DynamicPaintingSpec notPlaceable() {
		return new DynamicPaintingSpec(id, title, author, width, height, texture, false, slot);
	}

	public DynamicPaintingSpec withSlot(int value) {
		return new DynamicPaintingSpec(id, title, author, width, height, texture, placeable, value);
	}

	public int pixelsPerBlock() {
		return texture.width() / width;
	}
}
