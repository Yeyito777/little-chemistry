package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.art.ArtSheets;
import com.yeyito.littlechemistry.art.DynamicArtSpec;
import com.yeyito.littlechemistry.art.DynamicBannerPatternSpec;
import com.yeyito.littlechemistry.art.DynamicPaintingSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.world.item.DyeColor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Preview sheets for paintings and banner patterns: each painting enlarged and hung on a wall at in-game proportions,
 * each pattern dyed on banners of several base colours and on a shield, plus its raw mask.
 */
public final class ArtPreview {
	private static final int WALL_BLOCK = 64;
	private static final int[][] BANNER_COMBOS = {
			{DyeColor.WHITE.getId(), DyeColor.BLACK.getId()},
			{DyeColor.RED.getId(), DyeColor.YELLOW.getId()},
			{DyeColor.BLUE.getId(), DyeColor.WHITE.getId()},
			{DyeColor.BLACK.getId(), DyeColor.ORANGE.getId()},
			{DyeColor.LIME.getId(), DyeColor.GREEN.getId()}};

	private ArtPreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		DynamicArtSpec art = content.art();
		if (art == null) return sheets;
		for (DynamicPaintingSpec painting : art.paintings()) {
			String file = "painting_" + painting.id() + ".png";
			painting(painting).writePng(directory.resolve(file));
			sheets.add(new ContentPreview.Sheet(file, "painting \"" + painting.title() + "\" (" + painting.width() + "x"
					+ painting.height() + " blocks, " + painting.pixelsPerBlock() + " px per block): left, every pixel "
					+ "enlarged; right, hung on a stone wall at in-game proportions (one wall square = one block)"));
		}
		for (DynamicBannerPatternSpec pattern : art.patterns()) {
			String file = "pattern_" + pattern.id() + ".png";
			pattern(pattern).writePng(directory.resolve(file));
			sheets.add(new ContentPreview.Sheet(file, "banner pattern \"" + pattern.name() + "\": top, the mask on a "
					+ "checkerboard and dyed on banners (base colour / dye: white/black, red/yellow, blue/white, "
					+ "black/orange, lime/green); bottom, on shields" + (pattern.shield() == null
							? " (face derived from the banner face)" : " (your shield face)")
					+ " and the banner as one layer over another pattern colour"));
		}
		return sheets;
	}

	static PreviewImage painting(DynamicPaintingSpec painting) {
		int width = painting.texture().width();
		int height = painting.texture().height();
		PreviewTexture texture = ContentPreviewMeshes.texture(painting.id(), painting.texture());
		int texel = Math.max(1, 512 / Math.max(width, height));
		PreviewImage enlarged = new PreviewImage(width * texel + 32, height * texel + 48, PreviewImage.BACKGROUND);
		enlarged.texture(texture, 16, 36, texel, true);
		enlarged.label(painting.title() + (painting.author().isEmpty() ? "" : " - " + painting.author()), 6, 6);

		int wallWidth = (painting.width() + 2) * WALL_BLOCK;
		int wallHeight = (painting.height() + 2) * WALL_BLOCK;
		PreviewImage wall = new PreviewImage(wallWidth, wallHeight + 28, PreviewImage.BACKGROUND);
		for (int by = 0; by < painting.height() + 2; by++) {
			for (int bx = 0; bx < painting.width() + 2; bx++) {
				int shade = ((bx * 7 + by * 13) % 3) * 6;
				int grey = 0x7A + shade;
				wall.fill(bx * WALL_BLOCK, 28 + by * WALL_BLOCK, WALL_BLOCK, WALL_BLOCK, grey << 16 | grey << 8 | grey);
				wall.fill(bx * WALL_BLOCK, 28 + by * WALL_BLOCK, WALL_BLOCK, 2, 0x5E5E5E);
				wall.fill(bx * WALL_BLOCK, 28 + by * WALL_BLOCK, 2, WALL_BLOCK, 0x5E5E5E);
			}
		}
		int scale = WALL_BLOCK / painting.pixelsPerBlock();
		wall.fill(WALL_BLOCK + 4, 28 + WALL_BLOCK + 4, painting.width() * WALL_BLOCK, painting.height() * WALL_BLOCK, 0x303030);
		wall.texture(texture, WALL_BLOCK, 28 + WALL_BLOCK, scale, false);
		wall.label("on a wall", 6, 6);
		return PreviewImage.grid(List.of(enlarged, wall), 2);
	}

	static PreviewImage pattern(DynamicBannerPatternSpec pattern) {
		int faceWidth = DynamicBannerPatternSpec.BANNER_WIDTH * 2;
		int faceHeight = DynamicBannerPatternSpec.BANNER_HEIGHT * 2;
		int[] face = ArtSheets.bannerFace(pattern);
		int[] shield = ArtSheets.shieldFace(pattern);
		int scale = 3;
		List<PreviewImage> cells = new ArrayList<>();
		PreviewImage mask = new PreviewImage(faceWidth * scale + 24, faceHeight * scale + 64, PreviewImage.BACKGROUND);
		mask.texture(new PreviewTexture("mask", faceWidth, faceHeight, face), 12, 40, scale, true);
		mask.label("mask", 6, 6);
		cells.add(mask);
		for (int[] combo : BANNER_COMBOS) {
			DyeColor base = DyeColor.byId(combo[0]);
			DyeColor dye = DyeColor.byId(combo[1]);
			PreviewImage banner = new PreviewImage(faceWidth * scale + 24, faceHeight * scale + 64, PreviewImage.BACKGROUND);
			int left = 12;
			int top = 40;
			banner.fill(left - 6, top - 10, faceWidth * scale + 12, 6, 0x6B4F2A);
			banner.fill(left + faceWidth * scale / 2 - 3, top - 10, 6, faceHeight * scale + 16, 0x6B4F2A);
			dyed(banner, face, faceWidth, faceHeight, left, top, scale, base, dye);
			banner.label(base.getName() + " / " + dye.getName(), 6, 6);
			cells.add(banner);
		}
		int shieldWidth = DynamicBannerPatternSpec.SHIELD_WIDTH * 2;
		int shieldHeight = DynamicBannerPatternSpec.SHIELD_HEIGHT * 2;
		int shieldScale = 5;
		for (int[] combo : new int[][] {BANNER_COMBOS[0], BANNER_COMBOS[2], BANNER_COMBOS[3]}) {
			DyeColor base = DyeColor.byId(combo[0]);
			DyeColor dye = DyeColor.byId(combo[1]);
			PreviewImage image = new PreviewImage(shieldWidth * shieldScale + 40, shieldHeight * shieldScale + 64,
					PreviewImage.BACKGROUND);
			image.fill(14, 34, shieldWidth * shieldScale + 12, shieldHeight * shieldScale + 12, 0x5A4630);
			dyed(image, shield, shieldWidth, shieldHeight, 20, 40, shieldScale, base, dye);
			image.label("shield " + base.getName() + " / " + dye.getName(), 6, 6);
			cells.add(image);
		}
		// Layered over a vanilla-like stripe so the model sees how it combines.
		PreviewImage layered = new PreviewImage(faceWidth * scale + 24, faceHeight * scale + 64, PreviewImage.BACKGROUND);
		int[] stripe = new int[faceWidth * faceHeight];
		for (int y = 0; y < faceHeight; y++) {
			for (int x = 0; x < faceWidth; x++) if (y >= faceHeight * 2 / 3) stripe[y * faceWidth + x] = 0xFFFFFFFF;
		}
		dyed(layered, stripe, faceWidth, faceHeight, 12, 40, scale, DyeColor.CYAN, DyeColor.BLUE);
		overlay(layered, face, faceWidth, faceHeight, 12, 40, scale, DyeColor.WHITE);
		layered.label("over a stripe", 6, 6);
		cells.add(layered);
		return PreviewImage.grid(cells, 5);
	}

	/** A banner face: the base colour, then the mask multiplied by the dye colour, like the game's pattern layers. */
	private static void dyed(PreviewImage image, int[] mask, int width, int height, int left, int top, int scale,
			DyeColor base, DyeColor dye) {
		int baseRgb = base.getTextureDiffuseColor() & 0xFFFFFF;
		image.fill(left, top, width * scale, height * scale, baseRgb);
		overlay(image, mask, width, height, left, top, scale, dye);
	}

	private static void overlay(PreviewImage image, int[] mask, int width, int height, int left, int top, int scale,
			DyeColor dye) {
		int dyeRgb = dye.getTextureDiffuseColor();
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int pixel = mask[y * width + x];
				int alpha = pixel >>> 24;
				if (alpha == 0) continue;
				int under = image.get(left + x * scale, top + y * scale);
				int red = (pixel >> 16 & 0xFF) * (dyeRgb >> 16 & 0xFF) / 255;
				int green = (pixel >> 8 & 0xFF) * (dyeRgb >> 8 & 0xFF) / 255;
				int blue = (pixel & 0xFF) * (dyeRgb & 0xFF) / 255;
				int rgb = blend(under, red << 16 | green << 8 | blue, alpha);
				image.fill(left + x * scale, top + y * scale, scale, scale, rgb);
			}
		}
	}

	private static int blend(int under, int over, int alpha) {
		int red = ((under >> 16 & 0xFF) * (255 - alpha) + (over >> 16 & 0xFF) * alpha) / 255;
		int green = ((under >> 8 & 0xFF) * (255 - alpha) + (over >> 8 & 0xFF) * alpha) / 255;
		int blue = ((under & 0xFF) * (255 - alpha) + (over & 0xFF) * alpha) / 255;
		return red << 16 | green << 8 | blue;
	}

	/** Draws {@code texture} into a {@code size}-pixel square by nearest sampling, as the game fits an icon to a slot. */
	static void fit(PreviewImage image, PreviewTexture texture, int x, int y, int size) {
		for (int row = 0; row < size; row++) {
			int sourceY = row * texture.height() / size;
			for (int column = 0; column < size; column++) {
				int argb = texture.argb()[sourceY * texture.width() + column * texture.width() / size];
				int alpha = argb >>> 24;
				if (alpha == 0) continue;
				int rgb = alpha == 255 ? argb : blend(image.get(x + column, y + row), argb, alpha);
				image.fill(x + column, y + row, 1, 1, rgb);
			}
		}
	}
}
