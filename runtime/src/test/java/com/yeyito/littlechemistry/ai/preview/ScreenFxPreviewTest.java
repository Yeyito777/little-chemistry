package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.screenfx.DynamicFxOverlay;
import com.yeyito.littlechemistry.screenfx.DynamicFxSpec;
import com.yeyito.littlechemistry.screenfx.DynamicLightSpec;
import com.yeyito.littlechemistry.screenfx.DynamicScreenEffect;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenFxPreviewTest {
	@Test
	void writesBothSheetsAndTheEffectsShow(@TempDir Path directory) throws Exception {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 18; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 32; x++) row.append(x < 3 || x > 28 ? '1' : '0');
			rows.add(row.toString());
		}
		DynamicFxSpec fx = DynamicFxSpec.light(DynamicLightSpec.of(12, 0xFF9040))
				.withOverlay(new DynamicFxOverlay("frame", new DynamicTextureSpec(List.of("00000000", "102010FF"), rows)))
				.withEffect(DynamicScreenEffect.of("boom").envelope(0.05F, 0.3F, 1).flash(0xFFFFFF, 0.8F).shake(1, 15)
						.blur(5).roll(8))
				.withEffect(DynamicScreenEffect.of("goggles").whileHeld().overlay("frame", 1).grade(0.2F, 1.3F, 0.1F)
						.fog(0x204020, 1, 16));
		var sheets = ScreenFxPreview.write(fx, directory);
		assertEquals(2, sheets.size());
		assertTrue(Files.size(directory.resolve("screen-fx.png")) > 1000);
		assertTrue(Files.size(directory.resolve("light.png")) > 1000);

		PreviewImage plain = ScreenFxPreview.view(ScreenFxMixer.Frame.NEUTRAL, fx, 0);
		ScreenFxMixer.Frame flash = ScreenFxMixer.mix(List.of(new ScreenFxMixer.Layer("p", fx.effect("boom"), 1, 1)),
				0.2, 1, 1);
		PreviewImage flashed = ScreenFxPreview.view(flash, fx, 0.2);
		assertTrue(brightness(flashed) > brightness(plain) + 60, "a flash brightens the view");
		ScreenFxMixer.Frame goggles = ScreenFxMixer.mix(List.of(new ScreenFxMixer.Layer("p", fx.effect("goggles"), 1,
				1)), 1, 1, 1);
		PreviewImage framed = ScreenFxPreview.view(goggles, fx, 1);
		assertEquals(0xFF102010, framed.get(1, ScreenFxPreview.VIEW_H / 2), "the overlay frame covers the edge");
	}

	private static double brightness(PreviewImage image) {
		long total = 0;
		for (int pixel : image.pixels()) total += (pixel >> 16 & 255) + (pixel >> 8 & 255) + (pixel & 255);
		return total / (3.0 * image.pixels().length);
	}
}
