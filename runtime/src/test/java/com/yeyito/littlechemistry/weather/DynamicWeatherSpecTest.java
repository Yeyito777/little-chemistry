package com.yeyito.littlechemistry.weather;

import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.worldgen.DynamicBiomeFilter;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicWeatherSpecTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	static DynamicWeatherSpec acidAndAurora() {
		return DynamicWeatherSpec.of(
				DynamicWeatherEvent.of("acid_rain", "Acid Rain").lasting(90, 240).natural(0.04F)
						.requiring(DynamicWeatherEvent.Condition.RAIN)
						.in(DynamicBiomeFilter.overworld().withBiomes("#minecraft:is_forest"))
						.withPrecipitation(DynamicPrecipitation.rain(0x9CFF3A).withOpacity(0.8F).withWind(0.4F)
								.withGroundParticles("smoke", 3))
						.withSky(DynamicSkyTint.none().withSky(0x8FAF3A, 0.6F).withFog(0x9DB04A, 0.7F, 96)
								.withClouds(0x7C8F2A, 0.8F, 1).withLight(0.7F, 0xC0FF80, 0.4F))
						.withLoopSound("minecraft:weather.rain", 0.6F),
				DynamicWeatherEvent.of("green_aurora", "Green Aurora").lasting(300, 600).natural(0.1F)
						.at(DynamicWeatherEvent.Time.NIGHT)
						.withSkyObject(DynamicSkyObject.aurora(0x30FF80, 0x8040FF).withRate(1.5F))
						.withSky(DynamicSkyTint.none().withStars(0.9F, 0xC0FFD0)))
				.withSkyObject(DynamicSkyObject.planet(0xD09050, 0x804020, 4).withRing(0xC0B090).orbiting(3));
	}

	@Test
	void jsonRoundTripKeepsEverything() {
		DynamicWeatherSpec spec = acidAndAurora();
		String json = DynamicWeatherJson.encode(spec).toString();
		DynamicWeatherSpec back = DynamicWeatherJson.decode(JsonParser.parseString(json).getAsJsonObject());
		assertEquals(spec, back);
		assertEquals(json, DynamicWeatherJson.encode(back).toString());
	}

	@Test
	void limitsAreReportedTogether() {
		var outcome = ValidationProblems.collect(() -> DynamicWeatherSpec.of(
				DynamicWeatherEvent.of("Bad Id", "x").lasting(2, 1)
						.withPrecipitation(DynamicPrecipitation.rain(0x1000000).withDensity(5).withWind(9)),
				DynamicWeatherEvent.of("dup", "a"), DynamicWeatherEvent.of("dup", "b")));
		List<String> problems = outcome.problems();
		assertTrue(problems.stream().anyMatch(p -> p.contains("id \"Bad Id\"")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("duration")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.toLowerCase().contains("density")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.toLowerCase().contains("wind")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.toLowerCase().contains("dup")), problems::toString);
		assertThrows(IllegalArgumentException.class, () -> DynamicSkyObject.moon(0xFFFFFF, 90));
		assertThrows(IllegalArgumentException.class, () -> DynamicPrecipitation.particles("not_a_particle_xyz", 4));
		assertThrows(IllegalArgumentException.class, () -> {
			DynamicWeatherSpec many = DynamicWeatherSpec.of();
			for (int i = 0; i < 5; i++) many = many.withEvent(DynamicWeatherEvent.of("e" + i, "E"));
		});
	}

	@Test
	void emptySpecIsDroppedAndEventsAreFound() {
		assertTrue(DynamicWeatherSpec.of().isEmpty());
		DynamicWeatherSpec spec = acidAndAurora();
		assertNotNull(spec.event("green_aurora"));
		assertNull(spec.event("missing"));
		assertEquals(List.of("minecraft:overworld"), spec.skyDimensions());
	}

	@Test
	void envelopeFadesInAndOut() {
		ActiveWeather weather = new ActiveWeather(1, "c", "e", "minecraft:overworld", 100, 300, 40, null, false);
		assertEquals(0, weather.intensity(90));
		assertEquals(0.5F, weather.intensity(120), 1e-4);
		assertEquals(1, weather.intensity(200));
		assertEquals(0.5F, weather.intensity(280), 1e-4);
		assertEquals(0, weather.intensity(300));
		ActiveWeather forever = weather.withEnd(-1);
		assertTrue(forever.infinite());
		assertEquals(1, forever.intensity(1_000_000));
	}

	@Test
	void zonesFadePastTheirRadius() {
		ActiveWeather.Zone zone = new ActiveWeather.Zone(0, 64, 0, 32, null, -1);
		assertEquals(1, zone.weight(20, 0, 24));
		assertEquals(0.5, zone.weight(44, 0, 24), 1e-9);
		assertEquals(0, zone.weight(60, 0, 24));
		assertTrue(zone.contains(0, 31));
		assertEquals(256, new ActiveWeather.Zone(0, 0, 0, 999, null, -1).radius());
	}

	@Test
	void activeWeatherSurvivesPacketsAndDisk() {
		UUID owner = UUID.randomUUID();
		ActiveWeather weather = new ActiveWeather(7, "storm_idol", "acid_rain", "minecraft:overworld", 10, -1, 120,
				new ActiveWeather.Zone(1.5, 70, -3.5, 48, owner, 42), true);
		// On disk the network entity id is dropped (it is per session); the zone re-finds its entity by UUID.
		assertEquals(weather.withZone(weather.zone().at(1.5, 70, -3.5, -1)),
				ActiveWeather.fromJson(JsonParser.parseString(weather.toJson().toString()).getAsJsonObject()));
		// On the wire clients follow the entity by its network id, not its UUID.
		FriendlyByteBuf plain = new FriendlyByteBuf(Unpooled.buffer());
		weather.write(plain);
		weather.withZone(null).withEnd(500).write(plain);
		assertEquals(weather.withZone(new ActiveWeather.Zone(1.5, 70, -3.5, 48, null, 42)), ActiveWeather.read(plain));
		assertEquals(weather.withZone(null).withEnd(500), ActiveWeather.read(plain));
	}

	@Test
	void skyGeometryPlacesAndShadesObjects() {
		DynamicSkyObject fixed = DynamicSkyObject.moon(0xFFEEDD, 6).at(30, 90);
		Vector3f east = SkyGeometry.base(fixed);
		assertEquals(Math.cos(Math.toRadians(30)), east.x, 1e-5);
		assertEquals(0.5, east.y, 1e-5);
		assertEquals(0, east.z, 1e-5);
		Vector3f placed = SkyGeometry.direction(fixed.withMotion(DynamicSkyObject.Motion.FIXED), 0, (float) Math.PI, 0, 0);
		assertEquals(east.x, placed.x, 1e-5);
		// Centre of a full moon is lit and opaque; far away nothing is drawn.
		float[] centre = SkyGeometry.shade(fixed, east, east, 0, 1);
		assertNotNull(centre);
		assertTrue(centre[3] > 0.9F && centre[0] > 0.4F, java.util.Arrays.toString(centre));
		assertNull(SkyGeometry.shade(fixed, east, new Vector3f(-1, 0, 0), 0, 1));
		// A new moon is dark in the middle.
		float[] dark = SkyGeometry.shade(fixed.withPhase(0.5F), east, east, 0, 1);
		assertTrue(dark == null || dark[0] < centre[0] * 0.5F);
		// Orbiting bodies move with time; the stars-bound ones with the star angle.
		DynamicSkyObject orbit = fixed.orbiting(1);
		assertTrue(SkyGeometry.direction(orbit, 0, 0, 0, 0).distance(SkyGeometry.direction(orbit, 0, 0, 0, 6000)) > 0.5F);
		assertEquals(1, SkyGeometry.daylight(0), 1e-4);
		assertEquals(0, SkyGeometry.daylight((float) Math.PI), 1e-4);
		assertEquals(0, SkyGeometry.visibility(DynamicSkyObject.Visibility.NIGHT, 1), 1e-4);
	}

	@Test
	void descriptionNamesEveryEvent() {
		List<String> lines = WeatherDescription.lines(acidAndAurora());
		assertEquals(3, lines.size());
		assertTrue(lines.get(0).contains("acid_rain") && lines.get(0).contains("rain #9CFF3A"), lines::toString);
		assertTrue(lines.get(1).contains("aurora"), lines::toString);
		assertTrue(lines.get(2).startsWith("permanent body"), lines::toString);
	}
}
