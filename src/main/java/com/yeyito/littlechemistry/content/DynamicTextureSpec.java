package com.yeyito.littlechemistry.content;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * An indexed texture: RRGGBBAA palette plus rows of palette keys. A palette of at most 16 colours uses one hexadecimal
 * key per pixel (the original format, kept byte-identical); a larger palette of up to 256 colours uses two hexadecimal
 * digits per pixel. Generated factories usually build one from a workspace PNG with {@link #fromPng(String)}.
 */
public record DynamicTextureSpec(List<String> palette, List<String> rows) {
	private static final String KEYS = "0123456789ABCDEF";
	public static final int MAX_DIMENSION = 256;
	public static final int MAX_COLORS = 256;
	/** Palettes up to this size keep the original one-key-per-pixel rows. */
	public static final int SINGLE_KEY_COLORS = 16;

	public DynamicTextureSpec {
		palette = List.copyOf(palette);
		rows = List.copyOf(rows);
		if (palette.isEmpty() || palette.size() > MAX_COLORS) {
			throw new IllegalArgumentException("Texture palette must contain 1-256 colors");
		}
		for (String color : palette) {
			if (color == null || !color.matches("[0-9A-Fa-f]{8}")) {
				throw new IllegalArgumentException("Texture colors must use RRGGBBAA hexadecimal notation");
			}
		}
		if (rows.isEmpty() || rows.size() > MAX_DIMENSION) {
			throw new IllegalArgumentException("Texture height must be between 1 and 256 pixels");
		}
		int keyWidth = keyWidth(palette.size());
		int length = rows.getFirst() == null ? 0 : rows.getFirst().length();
		if (length % keyWidth != 0) {
			throw new IllegalArgumentException("Palettes over 16 colors use two hexadecimal digits per pixel");
		}
		int width = length / keyWidth;
		if (width < 1 || width > MAX_DIMENSION) {
			throw new IllegalArgumentException("Texture width must be between 1 and 256 pixels");
		}
		for (String row : rows) {
			if (row == null || row.length() != length) {
				throw new IllegalArgumentException("Every texture row must have the same width");
			}
			for (int x = 0; x < width; x++) {
				int paletteIndex = key(row, x, keyWidth);
				if (paletteIndex < 0 || paletteIndex >= palette.size()) {
					throw new IllegalArgumentException("Texture row refers to an undefined palette key");
				}
			}
		}
	}

	/**
	 * Loads a PNG authored in the generation workspace (path relative to the workspace, for example
	 * {@code textures/<id>/skin.png}). Only available while {@code verify} or {@code preview} runs the factory; the
	 * pixels are embedded in the definition, so the PNG is source rather than a runtime dependency.
	 */
	public static DynamicTextureSpec fromPng(String workspacePath) throws IOException {
		BufferedImage image = DynamicTexturePngSource.read(workspacePath);
		int width = image.getWidth();
		int height = image.getHeight();
		return fromArgb(width, height, image.getRGB(0, 0, width, height, null, 0, width));
	}

	/** Indexes row-major ARGB pixels; fully transparent pixels collapse to one transparent colour. */
	public static DynamicTextureSpec fromArgb(int width, int height, int[] argb) {
		if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
			throw new IllegalArgumentException("Texture must be 1-256 pixels on each side, not " + width + "x" + height);
		}
		if (argb == null || argb.length != width * height) {
			throw new IllegalArgumentException("Texture pixel array must contain width*height ARGB values");
		}
		java.util.LinkedHashMap<Integer, Integer> indexes = new java.util.LinkedHashMap<>();
		int[] keys = new int[argb.length];
		for (int index = 0; index < argb.length; index++) {
			int pixel = (argb[index] >>> 24) == 0 ? 0 : argb[index];
			Integer key = indexes.get(pixel);
			if (key == null) {
				key = indexes.size();
				indexes.put(pixel, key);
			}
			keys[index] = key;
		}
		if (indexes.size() > MAX_COLORS) {
			throw new IllegalArgumentException("Texture uses " + indexes.size() + " distinct colors; at most 256 are "
					+ "allowed (quantize it, e.g. PIL Image.quantize(256))");
		}
		List<String> palette = indexes.keySet().stream().map(DynamicTextureSpec::rgba).toList();
		int keyWidth = keyWidth(palette.size());
		List<String> rows = new java.util.ArrayList<>(height);
		for (int y = 0; y < height; y++) {
			StringBuilder row = new StringBuilder(width * keyWidth);
			for (int x = 0; x < width; x++) {
				int key = keys[y * width + x];
				if (keyWidth == 2) row.append(KEYS.charAt(key >>> 4));
				row.append(KEYS.charAt(key & 15));
			}
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(palette, rows);
	}

	public int width() {
		return rows.getFirst().length() / keyWidth(palette.size());
	}

	public int height() {
		return rows.size();
	}

	/** Row-major ARGB pixels. */
	public int[] argb() {
		int width = width();
		int keyWidth = keyWidth(palette.size());
		int[] colors = new int[palette.size()];
		for (int index = 0; index < colors.length; index++) colors[index] = argb(palette.get(index));
		int[] pixels = new int[width * rows.size()];
		for (int y = 0; y < rows.size(); y++) {
			String row = rows.get(y);
			for (int x = 0; x < width; x++) pixels[y * width + x] = colors[key(row, x, keyWidth)];
		}
		return pixels;
	}

	/**
	 * True when some pixel is partly transparent (0 < alpha < 255). Clients then draw the texture through translucent
	 * pipelines (glass, liquids, flames); cut-out and opaque textures keep the cutout ones. The client's
	 * {@code DynamicTranslucency} decides from the same pixels after upload.
	 */
	public boolean translucent() {
		for (int pixel : argb()) {
			int alpha = pixel >>> 24;
			if (alpha != 0 && alpha != 0xFF) return true;
		}
		return false;
	}

	public void requireDimensions(int expectedWidth, int expectedHeight) {
		if (width() != expectedWidth || height() != expectedHeight) {
			throw new IllegalArgumentException("Texture must be exactly " + expectedWidth + "x" + expectedHeight + " pixels");
		}
	}

	public void requireOpaque() {
		for (String color : palette) {
			if (!color.regionMatches(true, 6, "FF", 0, 2)) {
				throw new IllegalArgumentException("This block model requires fully opaque textures");
			}
		}
	}

	public void requireBinaryAlpha() {
		for (String color : palette) {
			String alpha = color.substring(6, 8);
			if (!alpha.equalsIgnoreCase("00") && !alpha.equalsIgnoreCase("FF")) {
				throw new IllegalArgumentException("Textures may use only fully transparent or fully opaque pixels");
			}
		}
	}

	public byte[] renderPng() throws IOException {
		int width = width();
		BufferedImage image = new BufferedImage(width, height(), BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, width, height(), argb(), 0, width);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(image, "PNG", output)) {
			throw new IOException("The Java runtime has no PNG writer");
		}
		return output.toByteArray();
	}

	static int keyWidth(int paletteSize) {
		return paletteSize <= SINGLE_KEY_COLORS ? 1 : 2;
	}

	static int key(String row, int x, int keyWidth) {
		if (keyWidth == 1) return KEYS.indexOf(Character.toUpperCase(row.charAt(x)));
		int high = KEYS.indexOf(Character.toUpperCase(row.charAt(2 * x)));
		int low = KEYS.indexOf(Character.toUpperCase(row.charAt(2 * x + 1)));
		return high < 0 || low < 0 ? -1 : high << 4 | low;
	}

	static int argb(String rgba) {
		int value = (int) Long.parseLong(rgba, 16);
		return value << 24 | value >>> 8;
	}

	static String rgba(int argb) {
		return String.format(java.util.Locale.ROOT, "%02X%02X%02X%02X", (argb >>> 16) & 255,
				(argb >>> 8) & 255, argb & 255, (argb >>> 24) & 255);
	}
}
