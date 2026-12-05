package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Readability checks for 2D art, written as instructions to the model that drew it. They reject only what will
 * clearly read badly in game: higher-resolution art that is a plain upscale of a smaller drawing, paintings without
 * the palette or contrast to read from across a room, and banner masks that are coloured (the loom's dye colours
 * them), nearly empty, nearly full, or speckled.
 */
public final class ArtChecks {
	static final int MAX_ART_PIXELS = 65_536;
	private static final int MASK_CHROMA = 40;

	private ArtChecks() {
	}

	/** A problem with a flat item icon, or null. 16x16 icons keep their existing rules. */
	public static String iconProblem(DynamicTextureSpec texture) {
		int size = texture.width();
		if (size == 16) return null;
		int[] argb = texture.argb();
		int visible = 0;
		for (int pixel : argb) if (pixel >>> 24 >= 128) visible++;
		if (visible < argb.length / 25) {
			return "The " + size + "x" + size + " icon has only " + visible + " visible pixels; fill the icon box like a "
					+ "16x16 icon would, the extra resolution is for detail";
		}
		int factor = upscaleFactor(argb, size, size);
		if (factor > 1) {
			return "The " + size + "x" + size + " icon is a " + factor + "x upscale of a " + size / factor + "x" + size / factor
					+ " drawing; draw it at " + size / factor + "x" + size / factor + " or use the resolution for real detail "
					+ "(facets, highlights, texture, outlines one pixel thin)";
		}
		return null;
	}

	public static List<String> paintingProblems(DynamicPaintingSpec painting) {
		List<String> problems = new ArrayList<>();
		String subject = "Painting '" + painting.id() + "': ";
		int[] argb = painting.texture().argb();
		int width = painting.texture().width();
		int height = painting.texture().height();
		Set<Integer> colours = new HashSet<>();
		for (int pixel : argb) colours.add(pixel);
		int minimum = Math.min(12, 4 + 2 * painting.width() * painting.height());
		if (colours.size() < minimum) {
			problems.add(subject + "uses " + colours.size() + " colours; a " + painting.width() + "x" + painting.height()
					+ " painting needs at least " + minimum + " (shades of each hue for light, shadow, and depth)");
		}
		double[] luminance = new double[argb.length];
		for (int index = 0; index < argb.length; index++) luminance[index] = luminance(argb[index]);
		double[] sorted = luminance.clone();
		java.util.Arrays.sort(sorted);
		double spread = sorted[(int) (sorted.length * 0.95)] - sorted[(int) (sorted.length * 0.05)];
		if (spread < 0.2) {
			problems.add(subject + "has too little contrast (the brightest and darkest 5% differ by "
					+ Math.round(spread * 100) + "% luminance; at least 20%): give it a clear light and dark");
		}
		int dominant = dominantShare(argb);
		if (dominant * 10 > argb.length * 7) {
			problems.add(subject + Math.round(dominant * 100.0 / argb.length) + "% of the canvas is one flat colour; "
					+ "paint the whole canvas (sky gradients, texture, a background)");
		}
		if (painting.pixelsPerBlock() == 32 && upscaleFactor(argb, width, height) > 1) {
			problems.add(subject + "is a 2x upscale of a 16-px-per-block drawing; draw it at " + width / 2 + "x"
					+ height / 2 + " or use the resolution for detail");
		}
		return problems;
	}

	public static List<String> patternProblems(DynamicBannerPatternSpec pattern) {
		List<String> problems = new ArrayList<>();
		maskProblems(problems, "Banner pattern '" + pattern.id() + "' banner face", pattern.banner().argb(),
				pattern.banner().width(), pattern.banner().height(), pattern.banner().width() == 40);
		if (pattern.shield() != null) {
			maskProblems(problems, "Banner pattern '" + pattern.id() + "' shield face", pattern.shield().argb(),
					pattern.shield().width(), pattern.shield().height(), pattern.shield().width() == 24);
		} else if (problems.isEmpty()) {
			int visible = 0;
			for (int pixel : ArtSheets.shieldFace(pattern)) if (pixel >>> 24 != 0) visible++;
			if (visible < 6) {
				problems.add("Banner pattern '" + pattern.id() + "' nearly vanishes when shrunk onto the shield's 12x22 face "
						+ "(" + visible + " pixels left at 2x); draw the shield face with withShield");
			}
		}
		return problems;
	}

	private static void maskProblems(List<String> problems, String subject, int[] argb, int width, int height,
			boolean doubled) {
		int visible = 0;
		int coloured = 0;
		int isolated = 0;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int pixel = argb[y * width + x];
				if (pixel >>> 24 == 0) continue;
				visible++;
				int red = pixel >> 16 & 0xFF;
				int green = pixel >> 8 & 0xFF;
				int blue = pixel & 0xFF;
				if (Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue)) > MASK_CHROMA) coloured++;
				if (!set(argb, width, height, x - 1, y) && !set(argb, width, height, x + 1, y)
						&& !set(argb, width, height, x, y - 1) && !set(argb, width, height, x, y + 1)) isolated++;
			}
		}
		int total = width * height;
		if (coloured > 0) {
			problems.add(subject + " has " + coloured + " coloured pixels; a pattern is a dye mask: paint it white "
					+ "(grey only to shade, darker grey = darker dye) on transparent, and the loom's dye colours it");
		}
		if (visible * 100 < total * 3) {
			problems.add(subject + " covers " + visible + " of " + total + " pixels; make the motif big enough to read "
					+ "on a banner (at least 3%)");
		} else if (visible * 100 > total * 92) {
			problems.add(subject + " covers almost the whole face; leave the banner's base colour showing around the "
					+ "motif (a full field is vanilla's base pattern)");
		}
		if (visible > 0 && isolated * 4 > visible) {
			problems.add(subject + " is speckled (" + isolated + " lone pixels): join it into solid shapes so it reads "
					+ "from a distance");
		}
		if (doubled && upscaleFactor(argb, width, height) > 1) {
			problems.add(subject + " is a 2x upscale of a base-size drawing; draw it at " + width / 2 + "x" + height / 2
					+ " or use the resolution for detail");
		}
	}

	private static boolean set(int[] argb, int width, int height, int x, int y) {
		return x >= 0 && y >= 0 && x < width && y < height && argb[y * width + x] >>> 24 != 0;
	}

	/** The largest factor (4 or 2) by which the image is made of uniform blocks, or 1. */
	static int upscaleFactor(int[] argb, int width, int height) {
		for (int factor : new int[] {4, 2}) {
			if (width % factor != 0 || height % factor != 0) continue;
			if (uniformBlocks(argb, width, height, factor)) return factor;
		}
		return 1;
	}

	private static boolean uniformBlocks(int[] argb, int width, int height, int factor) {
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				if (argb[y * width + x] != argb[(y - y % factor) * width + x - x % factor]) return false;
			}
		}
		return true;
	}

	static double luminance(int argb) {
		double red = (argb >> 16 & 0xFF) / 255.0;
		double green = (argb >> 8 & 0xFF) / 255.0;
		double blue = (argb & 0xFF) / 255.0;
		return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
	}

	private static int dominantShare(int[] argb) {
		java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
		int best = 0;
		for (int pixel : argb) best = Math.max(best, counts.merge(pixel, 1, Integer::sum));
		return best;
	}
}
