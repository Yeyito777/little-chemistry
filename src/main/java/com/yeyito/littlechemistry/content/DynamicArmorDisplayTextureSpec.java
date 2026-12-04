package com.yeyito.littlechemistry.content;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * An indexed Minecraft humanoid equipment texture. Unlike an armor item's 16x16 inventory icon,
 * this 64x32 UV sheet is wrapped around the equipped armor model.
 */
public record DynamicArmorDisplayTextureSpec(List<String> palette, List<String> rows) {
	public static final int WIDTH = 64;
	public static final int HEIGHT = 32;

	public DynamicArmorDisplayTextureSpec {
		palette = List.copyOf(palette);
		rows = List.copyOf(rows);
		if (palette.isEmpty() || palette.size() > DynamicTextureSpec.MAX_COLORS) {
			throw new IllegalArgumentException("Armor display texture palette must contain 1-256 colors");
		}
		for (String color : palette) {
			if (color == null || !color.matches("[0-9A-Fa-f]{8}")) {
				throw new IllegalArgumentException("Armor display texture colors must use RRGGBBAA hexadecimal notation");
			}
			String alpha = color.substring(6, 8);
			if (!alpha.equalsIgnoreCase("00") && !alpha.equalsIgnoreCase("FF")) {
				throw new IllegalArgumentException("Armor display textures may use only fully transparent or fully opaque pixels");
			}
		}
		if (rows.size() != HEIGHT) {
			throw new IllegalArgumentException("Armor display texture must contain exactly 32 rows");
		}
		int keyWidth = DynamicTextureSpec.keyWidth(palette.size());
		for (String row : rows) {
			if (row == null || row.length() != WIDTH * keyWidth) {
				throw new IllegalArgumentException("Every armor display texture row must contain exactly 64 palette keys"
						+ (keyWidth == 2 ? " of two hexadecimal digits" : ""));
			}
			for (int x = 0; x < WIDTH; x++) {
				int paletteIndex = DynamicTextureSpec.key(row, x, keyWidth);
				if (paletteIndex < 0 || paletteIndex >= palette.size()) {
					throw new IllegalArgumentException("Armor display texture row refers to an undefined palette key");
				}
			}
		}
	}

	/** Loads a 64x32 workspace PNG; see {@link DynamicTextureSpec#fromPng(String)}. */
	public static DynamicArmorDisplayTextureSpec fromPng(String workspacePath) throws IOException {
		return of(DynamicTextureSpec.fromPng(workspacePath));
	}

	public static DynamicArmorDisplayTextureSpec of(DynamicTextureSpec texture) {
		texture.requireDimensions(WIDTH, HEIGHT);
		return new DynamicArmorDisplayTextureSpec(texture.palette(), texture.rows());
	}

	/** Row-major ARGB pixels. */
	public int[] argb() {
		return new DynamicTextureSpec(palette, rows).argb();
	}

	public byte[] renderPng() throws IOException {
		BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, WIDTH, HEIGHT, argb(), 0, WIDTH);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(image, "PNG", output)) {
			throw new IOException("The Java runtime has no PNG writer");
		}
		return output.toByteArray();
	}
}
