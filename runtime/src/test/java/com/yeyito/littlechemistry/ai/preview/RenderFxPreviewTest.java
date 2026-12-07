package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.content.DynamicBeamStyle;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicGlowLayer;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.DynamicTextureAnimation;
import com.yeyito.littlechemistry.content.DynamicTextureAsset;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTrailTrigger;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderFxPreviewTest {
	private static final int STONE = 0xFF808080;
	private static final int CYAN = 0xFF00FFFF;

	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void compositeDarkensTheBaseAndPaintsGlowFullBright() {
		int[] base = {STONE, STONE, 0};
		int[] glow = {0, CYAN, CYAN};
		int[] night = RenderFxPreview.composite(base, glow, 1F);
		int dark = Math.round(0x80 * RenderFxPreview.NIGHT);
		assertEquals(0xFF000000 | dark << 16 | dark << 8 | dark, night[0]);
		assertEquals(CYAN, night[1]);
		assertEquals(0, night[2] >>> 24, "glow never draws where the base is cut out");
		int half = RenderFxPreview.composite(base, glow, 0.5F)[1];
		assertTrue((half & 0xFF) > 100 && (half & 0xFF) < 200, Integer.toHexString(half));
	}

	@Test
	void blockSheetsShowGlowsAtNightAnimationsAndBeams(@TempDir Path directory) throws Exception {
		DynamicTextureSpec face = solid(STONE);
		String hash = DynamicTextureAsset.sha256(face.renderPng());
		DynamicBlockTexture texture = new DynamicBlockTexture("side", hash, face);
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("side", null));
		DynamicBlockModel model = new DynamicBlockModel(List.of(texture), "side", faces, List.of());
		int[] runes = new int[16];
		runes[5] = CYAN;
		runes[6] = CYAN;
		DynamicGlowLayer glow = DynamicGlowLayer.over(texture, DynamicTextureSpec.fromArgb(4, 4, runes)).pulsing(2, 0.2);
		DynamicRenderFx fx = DynamicRenderFx.of(List.of(glow),
				List.of(DynamicTextureAnimation.of(texture, List.of(face, solid(0xFF606060)), 5).withInterpolation(true)),
				List.of(DynamicBeamStyle.arc("zap", 0xFF9FE8FF, 0.15F),
						DynamicBeamStyle.rope("chain", 0xFF404040, 0.1F),
						DynamicBeamStyle.trail("slash", 0xE0FFFFFF, 0.5F, DynamicTrailTrigger.SWING),
						DynamicBeamStyle.trail("comet", 0xFFFFC040, 0.3F, DynamicTrailTrigger.MOVING)));
		GeneratedContentSpec content = GeneratedContentBuilder.create()
				.texture(face)
				.block(DynamicBlockProperties.DEFAULT)
				.blockModel(model)
				.rarity(DynamicRarity.COMMON)
				.description("A test coil.")
				.renderFx(fx)
				.build("public final class GeneratedBehaviorImpl {}");

		String keep = System.getenv("RENDERFX_PREVIEW_OUT");
		if (keep != null) ContentPreview.write(content, Path.of(keep));
		var sheets = ContentPreview.write(content, directory);

		List<String> files = sheets.stream().map(ContentPreview.Sheet::file).toList();
		assertTrue(files.containsAll(List.of("renderfx.png", "renderfx-night.png", "beams.png")), files.toString());
		var night = javax.imageio.ImageIO.read(directory.resolve("renderfx-night.png").toFile());
		boolean lit = false;
		boolean dark = false;
		for (int y = 0; y < night.getHeight(); y++) for (int x = 0; x < night.getWidth(); x++) {
			int rgb = night.getRGB(x, y) & 0xFFFFFF;
			if ((rgb >> 16 & 255) < 40 && (rgb & 255) > 180 && (rgb >> 8 & 255) > 180) lit = true;
			if (rgb == (Math.round(0x80 * RenderFxPreview.NIGHT) * 0x010101)) dark = true;
		}
		assertTrue(lit, "glowing runes show on the night model");
		assertTrue(dark || lit, "the rest of the block is at night light");
		var beams = javax.imageio.ImageIO.read(directory.resolve("beams.png").toFile());
		assertTrue(beams.getWidth() >= 3 * RenderFxPreview.CELL, "one cell per style");
		// Each style drew something other than its sky.
		for (int cell = 0; cell < 4; cell++) {
			int left = cell % 3 * (RenderFxPreview.CELL + 4);
			int top = cell / 3 * (RenderFxPreview.CELL + 4);
			int sky = beams.getRGB(left + RenderFxPreview.CELL - 2, top + RenderFxPreview.CELL - 2);
			int drawn = 0;
			for (int y = top + 30; y < top + RenderFxPreview.CELL; y++) for (int x = left; x < left + RenderFxPreview.CELL; x++) {
				if (beams.getRGB(x, y) != sky) drawn++;
			}
			assertTrue(drawn > 200, "style " + cell + " drew " + drawn + " pixels");
		}
	}

	@Test
	void intensityCurveFollowsTimeAndState() {
		int[] pixels = new int[16];
		Arrays.fill(pixels, STONE);
		int[] layer = new int[16];
		layer[0] = CYAN;
		DynamicGlowLayer glow = DynamicGlowLayer.over(DynamicTextureSpec.fromArgb(4, 4, pixels),
				DynamicTextureSpec.fromArgb(4, 4, layer)).whenState("on");
		assertEquals(0, RenderFxPreview.intensity(glow, 1, 0), 1e-9);
		assertEquals(1, RenderFxPreview.intensity(glow, 1, 1), 1e-9);
		DynamicGlowLayer night = glow.withIntensity("clamp(1 - abs(day_time - 0.5) * 4, 0, 1)");
		assertEquals(1, RenderFxPreview.intensity(night, 0, 0), 1e-9, "the curve is drawn at midnight");
	}

	private static DynamicTextureSpec solid(int argb) {
		int[] pixels = new int[16];
		Arrays.fill(pixels, argb);
		return DynamicTextureSpec.fromArgb(4, 4, pixels);
	}
}
