package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ambience.AmbienceCondition;
import com.yeyito.littlechemistry.ambience.AmbienceLayer;
import com.yeyito.littlechemistry.ambience.AmbienceStinger;
import com.yeyito.littlechemistry.ambience.AtmosphereLook;
import com.yeyito.littlechemistry.ambience.DynamicAtmosphere;
import com.yeyito.littlechemistry.dimension.DynamicDimensionSpec;
import com.yeyito.littlechemistry.dimension.DynamicRealmBiome;
import com.yeyito.littlechemistry.dimension.DynamicRealmSky;
import com.yeyito.littlechemistry.dimension.DynamicRealmTerrain;
import com.yeyito.littlechemistry.sound.DynamicSound;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AtmospherePreviewTest {
	static DynamicSound sound(String name) throws Exception {
		try (InputStream input = AtmospherePreviewTest.class.getResourceAsStream("/little_chemistry/sounds/" + name)) {
			return DynamicSound.parse(new String(input.readAllBytes(), StandardCharsets.UTF_8));
		}
	}

	@Test
	void rendersBedStingersAndLook(@TempDir Path directory) throws Exception {
		DynamicSound loop = sound("steam_loop.json");
		DynamicSound call = sound("creature_call.json");
		DynamicAtmosphere atmosphere = DynamicAtmosphere.of()
				.withBed(AmbienceLayer.of("hum", loop.id(), 0.4F).spread(2, 6, 4),
						AmbienceLayer.of("cave", "minecraft:ambient.cave", 0.3F))
				.withStinger(AmbienceStinger.of("far", 6, 10, call.id()).at(AmbienceStinger.Placement.AROUND, 20, 40)
						.echoes(1, 0.3F, 0.5F).when(AmbienceCondition.ALWAYS.dark(3).after(5)))
				.withLook(AtmosphereLook.vanilla().withFog(0x101418, 2, 32).withSkyHidden().withLight(0.3F, 0.8F, -1, 0.04F)
						.withGamma(0, 0.3F).withVignette(0.5F, 0).withGrain(0.3F).withGrade(0.7F, 1.1F, 0));
		AtmospherePreview.Audio audio = AtmospherePreview.render(atmosphere, List.of(loop, call));
		double rms = 0;
		for (float sample : audio.samples()) rms += sample * sample;
		rms = Math.sqrt(rms / audio.samples().length);
		assertTrue(rms > 0.01, "bed audible: rms " + rms);
		assertTrue(audio.notes().contains("stinger far fired"), audio.notes());
		assertTrue(audio.notes().contains("echo 1"), audio.notes());
		assertTrue(audio.notes().contains("minecraft:ambient.cave"), audio.notes());
		DynamicDimensionSpec spec = DynamicDimensionSpec.realm(DynamicRealmTerrain.voidWorld())
				.withSky(DynamicRealmSky.open()).withBiome(DynamicRealmBiome.of("hollow")).withAtmosphere(atmosphere);
		AtmospherePreview.look(spec).writePng(directory.resolve("look.png"));
		assertTrue(directory.resolve("look.png").toFile().length() > 1000);
		System.out.println(audio.notes());
	}

	@Test
	void auditionsStingersTooRareForTheMix() throws Exception {
		DynamicSound loop = sound("steam_loop.json");
		DynamicSound call = sound("creature_call.json");
		DynamicAtmosphere atmosphere = DynamicAtmosphere.of()
				.withBed(AmbienceLayer.of("hum", loop.id(), 0.4F))
				.withStinger(AmbienceStinger.of("rare", 120, 300, call.id()).echoes(1, 0.4F, 0.5F)
						.when(AmbienceCondition.ALWAYS.after(90)),
						AmbienceStinger.of("often", 3, 5, call.id()));
		AtmospherePreview.Audio audio = AtmospherePreview.render(atmosphere, List.of(loop, call));
		assertTrue(audio.notes().contains("stinger rare fired 0 time(s)"), audio.notes());
		assertTrue(audio.notes().contains("auditioned once"), audio.notes());
		assertTrue(audio.notes().contains("(audition)"), audio.notes());
		assertTrue(audio.notes().lines().filter(line -> line.startsWith("stinger often")).noneMatch(
				line -> line.contains("auditioned")), audio.notes());
	}
}
