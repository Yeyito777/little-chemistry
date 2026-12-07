package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;

/**
 * An AI-invented banner pattern. {@code banner} is the pattern on the banner's 20x40 face (or 40x80 for twice the
 * detail) as a dye mask: white or grey pixels where the loom's dye goes (grey darkens it), transparent elsewhere, like
 * vanilla's pattern textures. {@code shield} is the same for the shield's 12x22 face (24x44 at 2x); when null it is
 * derived from the banner face. Committing binds it to one of the {@link #SLOTS} datapack banner-pattern carriers
 * ({@code little_chemistry:pattern_<n>}); the content item is its pattern item in the loom, and the layers it makes
 * copy onto shields like any other pattern.
 *
 * @param slot the carrier slot, or -1 before the definition is committed
 */
public record DynamicBannerPatternSpec(String id, String name, DynamicTextureSpec banner, DynamicTextureSpec shield,
		int slot) {
	public static final int SLOTS = 64;
	public static final int BANNER_WIDTH = 20;
	public static final int BANNER_HEIGHT = 40;
	public static final int SHIELD_WIDTH = 12;
	public static final int SHIELD_HEIGHT = 22;
	public static final int MAX_NAME = 40;

	public DynamicBannerPatternSpec {
		DynamicArtSpec.requireId(id, "Banner pattern");
		name = name == null ? "" : name.strip();
		if (name.isEmpty() || name.length() > MAX_NAME) {
			throw new IllegalArgumentException("Banner pattern '" + id + "' needs a name of 1-" + MAX_NAME + " characters");
		}
		if (banner == null) throw new IllegalArgumentException("Banner pattern '" + id + "' needs its banner face texture");
		if (scale(banner, BANNER_WIDTH, BANNER_HEIGHT) == 0) {
			throw new IllegalArgumentException("Banner pattern '" + id + "' face must be 20x40 or 40x80 pixels, not "
					+ banner.width() + "x" + banner.height());
		}
		if (shield != null && scale(shield, SHIELD_WIDTH, SHIELD_HEIGHT) == 0) {
			throw new IllegalArgumentException("Banner pattern '" + id + "' shield face must be 12x22 or 24x44 pixels, not "
					+ shield.width() + "x" + shield.height());
		}
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Banner pattern carrier slot is out of range");
	}

	public static DynamicBannerPatternSpec of(String id, String name, DynamicTextureSpec banner) {
		return new DynamicBannerPatternSpec(id, name, banner, null, -1);
	}

	/** Draws the shield's face separately instead of deriving it from the banner face. */
	public DynamicBannerPatternSpec withShield(DynamicTextureSpec value) {
		return new DynamicBannerPatternSpec(id, name, banner, value, slot);
	}

	public DynamicBannerPatternSpec withSlot(int value) {
		return new DynamicBannerPatternSpec(id, name, banner, shield, value);
	}

	/** 1 or 2 for a face of the base size or twice it, else 0. */
	static int scale(DynamicTextureSpec texture, int width, int height) {
		if (texture.width() == width && texture.height() == height) return 1;
		if (texture.width() == 2 * width && texture.height() == 2 * height) return 2;
		return 0;
	}
}
