package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.weather.DynamicPrecipitation;
import com.yeyito.littlechemistry.weather.DynamicSkyObject;
import com.yeyito.littlechemistry.weather.DynamicSkyTint;
import com.yeyito.littlechemistry.weather.DynamicWeatherEvent;
import com.yeyito.littlechemistry.weather.DynamicWeatherSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class WeatherPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static int count(Path image, IntPredicate match) throws Exception {
		BufferedImage read = ImageIO.read(image.toFile());
		int count = 0;
		for (int y = 0; y < read.getHeight(); y++) for (int x = 0; x < read.getWidth(); x++) if (match.test(read.getRGB(x, y))) count++;
		return count;
	}

	@Test
	void skyPanoramasShowTintsObjectsAndPrecipitation(@TempDir Path temporary) throws Exception {
		String out = System.getenv("LC_WEATHER_PREVIEW_OUT");
		Path directory = out == null ? temporary : Path.of(out);
		DynamicWeatherSpec weather = DynamicWeatherSpec.of(
				DynamicWeatherEvent.of("acid_rain", "Acid Rain").natural(0.04F)
						.withPrecipitation(DynamicPrecipitation.rain(0x9CFF3A).withOpacity(0.9F).withWind(0.3F))
						.withSky(DynamicSkyTint.none().withSky(0x8FAF3A, 0.7F).withFog(0x9DB04A, 0.8F, 64)),
				DynamicWeatherEvent.of("blood_moon", "Blood Moon")
						.withSky(DynamicSkyTint.none().withMoon(0xFF2A1A, 1, 2).withSky(0x300808, 0.6F))
						.withSkyObject(DynamicSkyObject.aurora(0x30FF80, 0x8040FF).at(30, 0))
						.withSkyObject(DynamicSkyObject.meteors(0xFFD080, 60).at(55, 90))
						.withSkyObject(DynamicSkyObject.comet(0xE0F0FF, 0x80A0FF, 30).at(35, 200).withMotion(DynamicSkyObject.Motion.FIXED)))
				.withSkyObject(DynamicSkyObject.planet(0xD09050, 0x804020, 9).withRing(0xC0B090).at(40, 180)
						.withMotion(DynamicSkyObject.Motion.FIXED));
		DynamicTextureSpec icon = new DynamicTextureSpec(List.of("00000000", "40C040FF"),
				java.util.stream.Stream.generate(() -> "0000011111100000").limit(16).toList());
		GeneratedContentSpec content = GeneratedContentBuilder.create().texture(icon)
				.item(DynamicItemProperties.DEFAULT)
				.rarity(com.yeyito.littlechemistry.content.DynamicRarity.COMMON).description("Test.").weather(weather)
				.build(DynamicBehaviorSource.completeLegacySource(null));
		var sheets = ContentPreview.write(content, directory);
		assertTrue(sheets.stream().anyMatch(s -> s.file().equals("weather-acid_rain.png")), sheets::toString);
		assertTrue(sheets.stream().anyMatch(s -> s.file().equals("weather-blood_moon.png")), sheets::toString);
		assertTrue(sheets.stream().anyMatch(s -> s.file().equals("weather-sky.png")), sheets::toString);
		int acid = count(directory.resolve("weather-acid_rain.png"),
				rgb -> (rgb >> 8 & 0xFF) > 140 && (rgb >> 16 & 0xFF) < 190 && (rgb & 0xFF) < 110);
		assertTrue(acid > 20_000, "acid-green pixels: " + acid);
		int aurora = count(directory.resolve("weather-blood_moon.png"),
				rgb -> (rgb >> 8 & 0xFF) > 110 && (rgb >> 16 & 0xFF) < 90);
		assertTrue(aurora > 500, "aurora pixels: " + aurora);
		int planet = count(directory.resolve("weather-sky.png"),
				rgb -> (rgb >> 16 & 0xFF) > 150 && (rgb >> 8 & 0xFF) > 80 && (rgb & 0xFF) < 110);
		assertTrue(planet > 200, "planet pixels: " + planet);
	}
}
