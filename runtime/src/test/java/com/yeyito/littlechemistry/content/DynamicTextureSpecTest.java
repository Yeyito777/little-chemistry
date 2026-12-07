package com.yeyito.littlechemistry.content;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class DynamicTextureSpecTest {
	@Test
	void translucentMeansSomePixelIsPartlyTransparent() {
		assertFalse(DynamicTextureSpec.fromArgb(2, 1, new int[] {0xFF112233, 0x00000000}).translucent(), "cutout");
		assertTrue(DynamicTextureSpec.fromArgb(2, 1, new int[] {0xFF112233, 0x80AACCFF}).translucent(), "glass");
		assertFalse(new DynamicTextureSpec(List.of("FFFFFFFF", "FFFFFF80"), List.of("00")).translucent(),
				"an unused translucent palette entry draws nothing");
	}

	@Test
	void legacySixteenColorTexturesRenderByteIdentically() throws Exception {
		List<String> palette = List.of("00000000", "a0c0e0ff", "112233FF");
		List<String> rows = List.of("0120", "1a01".replace('a', '2'), "2210", "0000");
		DynamicTextureSpec texture = new DynamicTextureSpec(palette, rows);
		assertEquals(4, texture.width());
		assertArrayEquals(legacyRenderPng(palette, rows), texture.renderPng());
	}

	@Test
	void largePalettesUseTwoHexDigitsPerPixelAndRoundTrip() throws Exception {
		int width = 128, height = 96;
		int[] argb = new int[width * height];
		for (int index = 0; index < argb.length; index++) argb[index] = 0xFF000000 | (index % 200) * 0x010203;
		DynamicTextureSpec texture = DynamicTextureSpec.fromArgb(width, height, argb);
		assertEquals(200, texture.palette().size());
		assertEquals(width * 2, texture.rows().getFirst().length());
		assertEquals(width, texture.width());
		assertArrayEquals(argb, texture.argb());
		DynamicTextureSpec copy = new DynamicTextureSpec(texture.palette(), texture.rows());
		assertArrayEquals(texture.renderPng(), copy.renderPng());
		BufferedImage decoded = ImageIO.read(new java.io.ByteArrayInputStream(texture.renderPng()));
		assertEquals(argb[777], decoded.getRGB(777 % width, 777 / width));
	}

	@Test
	void smallPalettesFromPixelsStayInTheOriginalFormat() {
		DynamicTextureSpec texture = DynamicTextureSpec.fromArgb(2, 2,
				new int[] {0xFFFF0000, 0x00123456, 0x00000000, 0xFF00FF00});
		assertEquals(List.of("FF0000FF", "00000000", "00FF00FF"), texture.palette());
		assertEquals(List.of("01", "12"), texture.rows());
	}

	@Test
	void enforcesColorAndSizeLimits() {
		int[] many = new int[300];
		for (int index = 0; index < many.length; index++) many[index] = 0xFF000000 | index;
		IllegalArgumentException colors = assertThrows(IllegalArgumentException.class,
				() -> DynamicTextureSpec.fromArgb(20, 15, many));
		assertTrue(colors.getMessage().contains("300 distinct colors"), colors.getMessage());
		assertThrows(IllegalArgumentException.class, () -> DynamicTextureSpec.fromArgb(257, 1, new int[257]));
		List<String> palette = new ArrayList<>();
		for (int index = 0; index < 17; index++) palette.add(String.format("%06XFF", index));
		assertThrows(IllegalArgumentException.class, () -> new DynamicTextureSpec(palette, List.of("000")),
				"odd-length rows are invalid with two-digit keys");
		assertThrows(IllegalArgumentException.class, () -> new DynamicTextureSpec(palette, List.of("11")),
				"key 0x11 is outside a 17-color palette");
		assertEquals(256, new DynamicTextureSpec(List.of("000000FF"), List.of("0".repeat(256))).width());
	}

	@Test
	void loadsWorkspacePngsOnlyWhileAFactoryRuns(@TempDir Path root) throws Exception {
		BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) image.setRGB(x, y, x < 32 ? 0xFF000000 | x * 4 << 8 : 0);
		Path file = root.resolve("textures/robe/sheet.png");
		Files.createDirectories(file.getParent());
		ImageIO.write(image, "PNG", file.toFile());

		assertThrows(IllegalStateException.class, () -> DynamicTextureSpec.fromPng("textures/robe/sheet.png"));
		DynamicTextureSpec texture = DynamicTexturePngSource.with(root,
				() -> DynamicTextureSpec.fromPng("textures/robe/sheet.png"));
		assertEquals(64, texture.width());
		assertEquals(33, texture.palette().size());
		assertEquals(0xFF000000 | 31 * 4 << 8, texture.argb()[31]);
		DynamicArmorDisplayTextureSpec sheet = DynamicTexturePngSource.with(root,
				() -> DynamicArmorDisplayTextureSpec.fromPng("textures/robe/sheet.png"));
		assertArrayEquals(texture.argb(), sheet.argb());
		assertThrows(IllegalArgumentException.class, () -> DynamicTexturePngSource.with(root,
				() -> DynamicTextureSpec.fromPng("../outside.png")));
		assertThrows(IllegalArgumentException.class, () -> DynamicTexturePngSource.with(root,
				() -> DynamicTextureSpec.fromPng("textures/robe/missing.png")));
	}

	/** The exact pre-5.5 implementation, kept here so content hashes provably never change. */
	private static byte[] legacyRenderPng(List<String> palette, List<String> rows) throws Exception {
		String keys = "0123456789ABCDEF";
		BufferedImage image = new BufferedImage(rows.getFirst().length(), rows.size(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < rows.size(); y++) {
			String row = rows.get(y);
			for (int x = 0; x < row.length(); x++) {
				String rgba = palette.get(keys.indexOf(Character.toUpperCase(row.charAt(x))));
				int red = Integer.parseInt(rgba.substring(0, 2), 16);
				int green = Integer.parseInt(rgba.substring(2, 4), 16);
				int blue = Integer.parseInt(rgba.substring(4, 6), 16);
				int alpha = Integer.parseInt(rgba.substring(6, 8), 16);
				image.setRGB(x, y, alpha << 24 | red << 16 | green << 8 | blue);
			}
		}
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		ImageIO.write(image, "PNG", output);
		return output.toByteArray();
	}
}
