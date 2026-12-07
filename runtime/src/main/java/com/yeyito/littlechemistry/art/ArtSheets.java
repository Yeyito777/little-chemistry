package com.yeyito.littlechemistry.art;

/**
 * Lays an invented banner pattern's face onto Minecraft's banner and shield UV sheets. Pattern sprites are reserved at
 * twice vanilla's 64x64 ({@link #SHEET}); a base-size face is doubled pixel for pixel, so both sizes stay crisp and the
 * model's UVs (fractions of the sheet) are vanilla's.
 *
 * <p>Banner flag box (20x40x1 at texture offset 0,0): front face at (1,1)-(21,41), back at (22,1)-(42,41) mirrored
 * like vanilla's pattern textures, edges from the face's border pixels. Shield plate box (12x22x1): front at
 * (1,1)-(13,23) and its edges; the back keeps the shield's wood.</p>
 */
public final class ArtSheets {
	/** Side of a reserved pattern sprite (vanilla's 64 at 2x). */
	public static final int SHEET = 128;
	private static final int SCALE = 2;

	private ArtSheets() {
	}

	/** The banner face at 2x (40x80 ARGB). */
	public static int[] bannerFace(DynamicBannerPatternSpec pattern) {
		return atDoubleSize(pattern.banner().argb(), pattern.banner().width(), pattern.banner().height(),
				DynamicBannerPatternSpec.BANNER_WIDTH * SCALE);
	}

	/** The shield face at 2x (24x44 ARGB): authored, or derived from the banner face. */
	public static int[] shieldFace(DynamicBannerPatternSpec pattern) {
		int width = DynamicBannerPatternSpec.SHIELD_WIDTH * SCALE;
		int height = DynamicBannerPatternSpec.SHIELD_HEIGHT * SCALE;
		if (pattern.shield() != null) {
			return atDoubleSize(pattern.shield().argb(), pattern.shield().width(), pattern.shield().height(), width);
		}
		return resample(bannerFace(pattern), DynamicBannerPatternSpec.BANNER_WIDTH * SCALE,
				DynamicBannerPatternSpec.BANNER_HEIGHT * SCALE, width, height);
	}

	public static int[] bannerSheet(DynamicBannerPatternSpec pattern) {
		int w = DynamicBannerPatternSpec.BANNER_WIDTH * SCALE;
		int h = DynamicBannerPatternSpec.BANNER_HEIGHT * SCALE;
		int[] face = bannerFace(pattern);
		int[] sheet = new int[SHEET * SHEET];
		int d = SCALE;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int pixel = face[y * w + x];
				sheet[(d + y) * SHEET + d + x] = pixel;
				// Back face: seen from behind, so mirrored left to right.
				sheet[(d + y) * SHEET + d + w + d + (w - 1 - x)] = pixel;
			}
			for (int edge = 0; edge < d; edge++) {
				sheet[(d + y) * SHEET + edge] = face[y * w];
				sheet[(d + y) * SHEET + d + w + edge] = face[y * w + w - 1];
			}
		}
		for (int edge = 0; edge < d; edge++) {
			for (int x = 0; x < w; x++) {
				sheet[edge * SHEET + d + x] = face[x];
				sheet[edge * SHEET + d + w + x] = face[(h - 1) * w + x];
			}
		}
		return sheet;
	}

	public static int[] shieldSheet(DynamicBannerPatternSpec pattern) {
		int w = DynamicBannerPatternSpec.SHIELD_WIDTH * SCALE;
		int h = DynamicBannerPatternSpec.SHIELD_HEIGHT * SCALE;
		int[] face = shieldFace(pattern);
		int[] sheet = new int[SHEET * SHEET];
		int d = SCALE;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) sheet[(d + y) * SHEET + d + x] = face[y * w + x];
			for (int edge = 0; edge < d; edge++) {
				sheet[(d + y) * SHEET + edge] = face[y * w];
				sheet[(d + y) * SHEET + d + w + edge] = face[y * w + w - 1];
			}
		}
		for (int edge = 0; edge < d; edge++) {
			for (int x = 0; x < w; x++) {
				sheet[edge * SHEET + d + x] = face[x];
				sheet[edge * SHEET + d + w + x] = face[(h - 1) * w + x];
			}
		}
		return sheet;
	}

	/** {@code source} as-is when it is already {@code targetWidth} wide, else doubled pixel for pixel. */
	static int[] atDoubleSize(int[] source, int width, int height, int targetWidth) {
		if (width == targetWidth) return source.clone();
		int[] result = new int[width * 2 * height * 2];
		for (int y = 0; y < height * 2; y++) {
			for (int x = 0; x < width * 2; x++) result[y * width * 2 + x] = source[(y / 2) * width + x / 2];
		}
		return result;
	}

	/** Area resample of a mask: a target pixel is set where at least half its area is covered (colour averaged). */
	static int[] resample(int[] source, int width, int height, int targetWidth, int targetHeight) {
		int[] result = new int[targetWidth * targetHeight];
		for (int ty = 0; ty < targetHeight; ty++) {
			double y0 = (double) ty * height / targetHeight;
			double y1 = (double) (ty + 1) * height / targetHeight;
			for (int tx = 0; tx < targetWidth; tx++) {
				double x0 = (double) tx * width / targetWidth;
				double x1 = (double) (tx + 1) * width / targetWidth;
				double area = 0;
				double alpha = 0;
				double red = 0;
				double green = 0;
				double blue = 0;
				for (int y = (int) Math.floor(y0); y < Math.ceil(y1); y++) {
					double cy = Math.min(y1, y + 1) - Math.max(y0, y);
					for (int x = (int) Math.floor(x0); x < Math.ceil(x1); x++) {
						double weight = cy * (Math.min(x1, x + 1) - Math.max(x0, x));
						int pixel = source[y * width + x];
						double a = (pixel >>> 24) / 255.0 * weight;
						area += weight;
						alpha += a;
						red += (pixel >> 16 & 0xFF) * a;
						green += (pixel >> 8 & 0xFF) * a;
						blue += (pixel & 0xFF) * a;
					}
				}
				if (alpha < area * 0.5) continue;
				result[ty * targetWidth + tx] = 0xFF000000 | (int) Math.round(red / alpha) << 16
						| (int) Math.round(green / alpha) << 8 | (int) Math.round(blue / alpha);
			}
		}
		return result;
	}
}
