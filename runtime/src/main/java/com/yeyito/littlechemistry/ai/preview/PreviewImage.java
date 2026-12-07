package com.yeyito.littlechemistry.ai.preview;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** A small opaque RGB canvas with the few drawing operations preview sheets need (no AWT fonts: headless-safe). */
public final class PreviewImage {
	public static final int BACKGROUND = 0xFF74787E;
	private static final int CHECKER_LIGHT = 0xFFB4B4B4;
	private static final int CHECKER_DARK = 0xFF8C8C8C;
	private static final int LABEL_SCALE = 2;
	private final int width;
	private final int height;
	private final int[] pixels;

	public PreviewImage(int width, int height, int background) {
		this.width = width;
		this.height = height;
		this.pixels = new int[width * height];
		java.util.Arrays.fill(pixels, background | 0xFF000000);
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	public int[] pixels() {
		return pixels;
	}

	public int get(int x, int y) {
		return pixels[y * width + x];
	}

	void set(int x, int y, int rgb) {
		if (x >= 0 && y >= 0 && x < width && y < height) pixels[y * width + x] = rgb | 0xFF000000;
	}

	public void fill(int x, int y, int w, int h, int rgb) {
		for (int row = Math.max(0, y); row < Math.min(height, y + h); row++) {
			for (int column = Math.max(0, x); column < Math.min(width, x + w); column++) {
				pixels[row * width + column] = rgb | 0xFF000000;
			}
		}
	}

	public void blit(PreviewImage source, int x, int y) {
		for (int row = 0; row < source.height; row++) {
			for (int column = 0; column < source.width; column++) set(x + column, y + row, source.get(column, row));
		}
	}

	/**
	 * Draws a texture enlarged with nearest-neighbour sampling; transparent texels show a checkerboard of one cell per
	 * texel, so transparency can never be mistaken for a colour.
	 */
	public void texture(PreviewTexture texture, int x, int y, int texelSize, boolean checker) {
		for (int ty = 0; ty < texture.height(); ty++) for (int tx = 0; tx < texture.width(); tx++) {
			int argb = texture.argb()[ty * texture.width() + tx];
			int alpha = argb >>> 24;
			int base = checker ? ((tx + ty & 1) == 0 ? CHECKER_LIGHT : CHECKER_DARK) : get(
					Math.min(width - 1, Math.max(0, x)), Math.min(height - 1, Math.max(0, y)));
			int rgb = alpha == 255 ? argb : blend(base, argb, alpha);
			fill(x + tx * texelSize, y + ty * texelSize, texelSize, texelSize, rgb);
		}
	}

	/** Draws a label with a built-in 3x5 pixel font, white with a dark shadow. */
	public void label(String text, int x, int y) {
		drawText(text, x + LABEL_SCALE, y + LABEL_SCALE, 0xFF202020);
		drawText(text, x, y, 0xFFFFFFFF);
	}

	/** The built-in 3x5 glyph of a character as 15 '0'/'1' cells, row by row (unknown characters are blank). */
	public static String glyph(char character) {
		return Font.glyph(Character.toUpperCase(character));
	}

	/** Draws text in a colour with a dark shadow, in the same 3x5 font as labels. */
	public void text(String text, int x, int y, int rgb) {
		drawText(text, x + LABEL_SCALE, y + LABEL_SCALE, 0xFF202020);
		drawText(text, x, y, rgb);
	}

	public static int textWidth(String text) {
		return text.length() * 4 * LABEL_SCALE;
	}

	public static int labelHeight() {
		return 5 * LABEL_SCALE + LABEL_SCALE;
	}

	public static PreviewImage grid(List<PreviewImage> cells, int columns) {
		int cellWidth = cells.stream().mapToInt(PreviewImage::width).max().orElse(1);
		int cellHeight = cells.stream().mapToInt(PreviewImage::height).max().orElse(1);
		int rows = (cells.size() + columns - 1) / columns;
		int gap = 4;
		PreviewImage sheet = new PreviewImage(columns * cellWidth + (columns - 1) * gap,
				rows * cellHeight + (rows - 1) * gap, 0xFF303030);
		for (int index = 0; index < cells.size(); index++) {
			sheet.blit(cells.get(index), (index % columns) * (cellWidth + gap), (index / columns) * (cellHeight + gap));
		}
		return sheet;
	}

	public void writePng(Path path) throws IOException {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, width, height, pixels, 0, width);
		Files.createDirectories(path.toAbsolutePath().getParent());
		Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
		try (OutputStream output = Files.newOutputStream(temporary)) {
			if (!ImageIO.write(image, "PNG", output)) throw new IOException("The Java runtime has no PNG writer");
		}
		Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
	}

	static int blend(int base, int argb, int alpha) {
		int red = ((base >> 16 & 255) * (255 - alpha) + (argb >> 16 & 255) * alpha) / 255;
		int green = ((base >> 8 & 255) * (255 - alpha) + (argb >> 8 & 255) * alpha) / 255;
		int blue = ((base & 255) * (255 - alpha) + (argb & 255) * alpha) / 255;
		return 0xFF000000 | red << 16 | green << 8 | blue;
	}

	private void drawText(String text, int x, int y, int rgb) {
		int cursor = x;
		for (char character : text.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
			String glyph = Font.glyph(character);
			for (int row = 0; row < 5; row++) for (int column = 0; column < 3; column++) {
				if (glyph.charAt(row * 3 + column) == '1') {
					fill(cursor + column * LABEL_SCALE, y + row * LABEL_SCALE, LABEL_SCALE, LABEL_SCALE, rgb);
				}
			}
			cursor += 4 * LABEL_SCALE;
		}
	}

	private static final class Font {
		private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-+/.:_ ()";
		private static final String[] GLYPHS = {
				"010101111101101", "110101110101110", "011100100100011", "110101101101110", "111100110100111",
				"111100110100100", "011100101101011", "101101111101101", "111010010010111", "001001001101010",
				"101101110101101", "100100100100111", "101111111101101", "110101101101101", "010101101101010",
				"110101110100100", "010101101110011", "110101110101101", "011100010001110", "111010010010010",
				"101101101101111", "101101101101010", "101101111111101", "101101010101101", "101101010010010",
				"111001010100111", "111101101101111", "010110010010111", "110001010100111", "110001010001110",
				"101101111001001", "111100110001110", "011100111101111", "111001010010010", "111101111101111",
				"111101111001110", "000000111000000", "000010111010000", "001001010100100", "000000000000010",
				"000010000010000", "000000000000111", "000000000000000", "010100100100010", "010001001001010"};

		static String glyph(char character) {
			int index = CHARACTERS.indexOf(character);
			return GLYPHS[index < 0 ? CHARACTERS.indexOf(' ') : index];
		}
	}
}
