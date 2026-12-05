package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class FluidPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void poolShowsTheFluidColourAndTheStoneBasin() throws Exception {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) rows.add((y % 3 == 0 ? "1" : "0").repeat(16));
		DynamicFluidSpec spec = DynamicFluidSpec.water(List.of(new DynamicTextureSpec(List.of("2050E0B0", "60A0FFB0"),
				rows))).withTint(0xFF40FF40).withFlow(5, 2, 4, false);
		PreviewImage image = PreviewRenderer.sheet(ContentPreviewMeshes.fluidPool(spec),
				List.of(new PreviewRenderer.View("north+east above", 45, 30)), 320, 1);
		int fluid = 0;
		int stone = 0;
		for (int pixel : image.pixels()) {
			int r = pixel >> 16 & 0xFF, g = pixel >> 8 & 0xFF, b = pixel & 0xFF;
			if (g > r + 30 && g > 60) fluid++;
			if (Math.abs(r - g) < 8 && Math.abs(g - b) < 8 && r > 90 && r < 140) stone++;
		}
		assertTrue(fluid > 2000, "tinted fluid pixels: " + fluid);
		assertTrue(stone > 2000, "stone pixels: " + stone);
		String out = System.getenv("LC_FLUID_PREVIEW_OUT");
		if (out != null) {
			Files.createDirectories(Path.of(out));
			image.writePng(Path.of(out, "pool-test.png"));
			PreviewRenderer.sheet(ContentPreviewMeshes.fluidPool(DynamicFluidSpec.lava(List.of(new DynamicTextureSpec(
					List.of("D04010FF", "FFB040FF"), rows)))), List.of(new PreviewRenderer.View("north+east above", 45, 30),
					new PreviewRenderer.View("south+east above", 135, 30), new PreviewRenderer.View("from above", 45, 70),
					new PreviewRenderer.View("east, level", 90, 5)), 320, 2).writePng(Path.of(out, "pool-lava.png"));
		}
	}
}
