package com.yeyito.littlechemistry.ambience;

import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmbienceTest {
	/** A settable listener. */
	static final class Probe implements AmbienceCondition.Probe {
		int light = 0;
		double y = 64;
		double nearest = Double.POSITIVE_INFINITY;
		boolean moving;
		float still = 100;
		float seconds = 100;
		String biome = "hollow";
		boolean near = true;
		boolean sky = true;
		long time = 6000;
		Map<String, Float> values = new HashMap<>();

		@Override public int light() { return light; }
		@Override public double eyeY() { return y; }
		@Override public double nearestPlayer() { return nearest; }
		@Override public boolean moving() { return moving; }
		@Override public float stillSeconds() { return still; }
		@Override public float secondsInDimension() { return seconds; }
		@Override public boolean inBiome(List<String> biomes) { return biomes.contains(biome); }
		@Override public boolean near(List<String> blocks, int radius) { return near; }
		@Override public boolean skyVisible() { return sky; }
		@Override public long dayTime() { return time; }
		@Override public float value(String key) { return values.getOrDefault(key, 0F); }
	}

	static DynamicAtmosphere sample() {
		return DynamicAtmosphere.of()
				.withBed(AmbienceLayer.of("hum", "hum", 0.45F).spread(2, 6, 4),
						AmbienceLayer.of("drips", "minecraft:ambient.cave", 0.3F).withFade(1.5F)
								.when(AmbienceCondition.ALWAYS.y(-64, 20)).scaledBy("fear"))
				.withStinger(AmbienceStinger.of("far_call", 45, 120, "call_a", "call_b", "call_c")
								.at(AmbienceStinger.Placement.AROUND, 30, 60).chance(0.6F).noRepeat(1)
								.when(AmbienceCondition.ALWAYS.dark(6).alone(32).after(20).inBiome("hollow")
										.near(8, "minecraft:stone", "#minecraft:logs", "content:glow_moss").time(13000, 1000)
										.value("fear", 0.2F, 1))
								.duck(0.4F, 4).echoes(2, 0.35F, 0.45F).cooldown(20),
						AmbienceStinger.of("creak", 25, 70, "creak").atBlock(6, "minecraft:oak_planks")
								.when(AmbienceCondition.ALWAYS.still(6).covered()))
				.withLook(AtmosphereLook.vanilla().withFog(0x0c0f12, 4, 40).withSkyHidden()
						.withLight(0.3F, 0.8F, 0.02F, 0.03F).withGamma(0, 0.35F).withTint(0x30102030)
						.withVignette(0.45F, 0x000000).withGrain(0.25F).withGrade(0.75F, 1.1F, 0.05F).withFade(3))
				.withMusic(AtmosphereMusic.of("song").withDelay(60, 200).withVolume(0.7F))
				.withoutVanillaAmbience().withVolume(0.9F)
				.withTransition(AtmosphereTransition.fadeFrom("arrive", 0xFF000000, 2.5F).withHold(0.5F)
						.withSound("arrive_swell", 0.8F, 1).withFx("other/flash").withBedDelay(2), true, false)
				.withTransition(AtmosphereTransition.fadeFrom("leave", 0xC0FFFFFF, 1), false, true);
	}

	@Test
	void jsonRoundTripsEveryField() {
		DynamicAtmosphere atmosphere = sample();
		var json = AtmosphereJson.encode(atmosphere);
		DynamicAtmosphere decoded = AtmosphereJson.decode(JsonParser.parseString(json.toString()).getAsJsonObject());
		assertEquals(atmosphere, decoded);
		assertEquals("{}", AtmosphereJson.encode(DynamicAtmosphere.NONE).toString());
		assertTrue(AtmosphereJson.decode(new com.google.gson.JsonObject()).isNone());
	}

	@Test
	void conditionsTestEachField() {
		Probe probe = new Probe();
		AmbienceCondition dark = AmbienceCondition.ALWAYS.dark(4);
		assertTrue(dark.test(probe));
		probe.light = 5;
		assertFalse(dark.test(probe));
		assertTrue(AmbienceCondition.ALWAYS.always());
		assertTrue(AmbienceCondition.ALWAYS.test(probe));
		probe.nearest = 10;
		assertFalse(AmbienceCondition.ALWAYS.alone(16).test(probe));
		assertTrue(AmbienceCondition.ALWAYS.alone(8).test(probe));
		probe.still = 3;
		assertFalse(AmbienceCondition.ALWAYS.still(5).test(probe));
		probe.moving = true;
		assertTrue(AmbienceCondition.ALWAYS.moving().test(probe));
		probe.time = 23500;
		assertTrue(AmbienceCondition.ALWAYS.time(13000, 1000).test(probe));
		probe.time = 6000;
		assertFalse(AmbienceCondition.ALWAYS.time(13000, 1000).test(probe));
		assertFalse(AmbienceCondition.ALWAYS.value("fear", 0.5F, 1).test(probe));
		probe.values.put("fear", 0.7F);
		assertTrue(AmbienceCondition.ALWAYS.value("fear", 0.5F, 1).test(probe));
		assertTrue(AmbienceCondition.ALWAYS.inBiome("hollow").test(probe));
		assertFalse(AmbienceCondition.ALWAYS.inBiome("other").test(probe));
		probe.seconds = 10;
		assertFalse(AmbienceCondition.ALWAYS.after(20).test(probe));
		assertTrue(AmbienceCondition.ALWAYS.before(20).test(probe));
		probe.sky = false;
		assertTrue(AmbienceCondition.ALWAYS.covered().test(probe));
		assertFalse(AmbienceCondition.ALWAYS.openSky().test(probe));
		probe.y = 30;
		assertFalse(AmbienceCondition.ALWAYS.y(-64, 20).test(probe));
	}

	@Test
	void outOfRangeValuesAreAllReportedTogether() {
		var outcome = ValidationProblems.collect(() -> DynamicAtmosphere.of()
				.withBed(new AmbienceLayer("hum", "hum", 2, 1, 9, 8, 0, 3, AmbienceCondition.ALWAYS, null))
				.withStinger(AmbienceStinger.of("x", 30, 10, "a").chance(0))
				.withLook(AtmosphereLook.vanilla().withGamma(0.8F, 0.2F).withTint(0xFF000000))
				.withTransition(AtmosphereTransition.fadeFrom("t", 0xFF000000, 1), false, false));
		List<String> problems = outcome.problems();
		assertTrue(problems.stream().anyMatch(p -> p.contains("gain")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("emitters")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("maxInterval")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("chance")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("gammaMin")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("tint")), problems::toString);
		assertThrows(IllegalArgumentException.class, () -> AmbienceLayer.of("Bad Id", "hum", 1));
		assertThrows(IllegalArgumentException.class, () -> new DynamicAtmosphere(List.of(), List.of(),
				AtmosphereLook.VANILLA, null, true, 1, List.of(), "missing", null));
	}

	private record Fired(double at, AmbienceEngine.Firing firing) {
	}

	private static List<Fired> run(DynamicAtmosphere atmosphere, Probe probe, double seconds, long seed,
			AmbienceEngine[] out) {
		AmbienceEngine engine = new AmbienceEngine(atmosphere, seed, 0);
		if (out != null) out[0] = engine;
		List<Fired> fired = new ArrayList<>();
		for (int tick = 0; tick < seconds * 20; tick++) {
			engine.tick(0.05F, probe, firing -> fired.add(new Fired(engine.clock(), firing)));
		}
		return fired;
	}

	@Test
	void stingersFireAtTheirRateWithCooldownNoRepeatAndEchoes() {
		DynamicAtmosphere atmosphere = DynamicAtmosphere.of().withStinger(
				AmbienceStinger.of("a", 10, 20, "x", "y", "z").noRepeat(1).echoes(2, 0.3F, 0.5F));
		List<Fired> fired = run(atmosphere, new Probe(), 3600, 1, null);
		List<Fired> main = fired.stream().filter(f -> f.firing().echo() == 0).toList();
		assertEquals(main.size() * 2, fired.size() - main.size(), "two echoes per firing");
		// Mean interval 15 s: about 240 firings an hour.
		assertTrue(main.size() > 200 && main.size() < 280, "fired " + main.size());
		for (int i = 1; i < main.size(); i++) {
			assertNotEquals(main.get(i - 1).firing().sound(), main.get(i).firing().sound(), "repeated a sound");
		}
		DynamicAtmosphere crowded = DynamicAtmosphere.of().withStinger(AmbienceStinger.of("p", 2, 4, "x").cooldown(8),
				AmbienceStinger.of("q", 2, 4, "y").cooldown(8));
		List<Fired> spaced = run(crowded, new Probe(), 600, 2, null);
		assertTrue(spaced.size() > 40, "fired " + spaced.size());
		for (int i = 1; i < spaced.size(); i++) {
			assertTrue(spaced.get(i).at() - spaced.get(i - 1).at() >= 8 - 1e-6, "global quiet after a firing");
		}
		Fired echo = fired.stream().filter(f -> f.firing().echo() == 2).findFirst().orElseThrow();
		assertEquals(0.25F, echo.firing().volume() / main.getFirst().firing().volume(), 0.01F);
	}

	@Test
	void conditionsGateStingersAndChanceThinsThem() {
		DynamicAtmosphere dark = DynamicAtmosphere.of().withStinger(AmbienceStinger.of("a", 5, 5, "x")
				.when(AmbienceCondition.ALWAYS.dark(4)));
		Probe lit = new Probe();
		lit.light = 12;
		assertEquals(0, run(dark, lit, 600, 2, null).size());
		assertEquals(119, run(dark, new Probe(), 600, 2, null).size(), 1);
		DynamicAtmosphere rare = DynamicAtmosphere.of().withStinger(AmbienceStinger.of("a", 5, 5, "x").chance(0.25F));
		int count = run(rare, new Probe(), 6000, 3, null).size();
		assertTrue(count > 240 && count < 360, "chance 0.25 of 1200 due: " + count);
		AmbienceEngine[] engine = new AmbienceEngine[1];
		run(dark, lit, 1, 4, engine);
		List<AmbienceEngine.Firing> forced = new ArrayList<>();
		assertTrue(engine[0].fireNow("a", forced::add));
		assertEquals(1, forced.size());
		assertFalse(engine[0].fireNow("nope", forced::add));
	}

	@Test
	void layersFadeWithTheirConditionAndDuckUnderStingers() {
		DynamicAtmosphere atmosphere = DynamicAtmosphere.of()
				.withBed(AmbienceLayer.of("deep", "hum", 0.5F).withFade(2).when(AmbienceCondition.ALWAYS.y(-64, 0)))
				.withStinger(AmbienceStinger.of("boom", 1, 1, "x").at(AmbienceStinger.Placement.HEAD, 0, 0).duck(0.5F, 3));
		AmbienceEngine engine = new AmbienceEngine(atmosphere, 5, 0);
		Probe probe = new Probe();
		probe.y = -10;
		for (int tick = 0; tick < 10; tick++) engine.tick(0.05F, probe, firing -> true);
		assertTrue(engine.layerLevel(0) > 0.03F && engine.layerLevel(0) < 0.1F, "fading in: " + engine.layerLevel(0));
		for (int tick = 0; tick < 60; tick++) engine.tick(0.05F, probe, firing -> true);
		assertTrue(engine.duck() > 0.4F, "ducked under the stinger: " + engine.duck());
		assertEquals(0.5F * 0.5F, engine.layerVolume(0, probe), 0.06F);
		probe.y = 30;
		DynamicAtmosphere quiet = DynamicAtmosphere.of().withBed(AmbienceLayer.of("deep", "hum", 0.5F).withFade(2)
				.when(AmbienceCondition.ALWAYS.y(-64, 0)));
		AmbienceEngine fading = new AmbienceEngine(quiet, 5, 0);
		probe.y = -10;
		for (int tick = 0; tick < 100; tick++) fading.tick(0.05F, probe, firing -> true);
		assertEquals(0.5F, fading.layerVolume(0, probe), 0.001F);
		probe.y = 30;
		for (int tick = 0; tick < 20; tick++) fading.tick(0.05F, probe, firing -> true);
		assertEquals(0.25F, fading.layerVolume(0, probe), 0.03F);
		for (int tick = 0; tick < 40; tick++) fading.tick(0.05F, probe, firing -> true);
		assertEquals(0, fading.layerVolume(0, probe), 0.001F);
		fading.leave();
		for (int tick = 0; tick < 60; tick++) fading.tick(0.05F, probe, firing -> true);
		assertTrue(fading.silent());
	}

	@Test
	void bedDelayHoldsTheBedAndStingers() {
		DynamicAtmosphere atmosphere = DynamicAtmosphere.of().withBed(AmbienceLayer.of("hum", "hum", 1))
				.withStinger(AmbienceStinger.of("a", 1, 1, "x"));
		AmbienceEngine engine = new AmbienceEngine(atmosphere, 6, 3);
		List<AmbienceEngine.Firing> fired = new ArrayList<>();
		Probe probe = new Probe();
		for (int tick = 0; tick < 50; tick++) engine.tick(0.05F, probe, fired::add);
		assertEquals(0, engine.layerLevel(0));
		assertTrue(fired.isEmpty());
		for (int tick = 0; tick < 100; tick++) engine.tick(0.05F, probe, fired::add);
		assertTrue(engine.layerLevel(0) > 0.9F);
		assertFalse(fired.isEmpty());
	}

	@Test
	void lookDarkensTheLightmapAndClampsBrightness() {
		AtmosphereLook dark = AtmosphereLook.vanilla().withLight(0.3F, 0.8F, -1, 0.03F).withGamma(0, 0.2F);
		float vanillaTorch = AtmosphereLight.luminance(14, 0, 0, 0, 1, AtmosphereLook.VANILLA, 1);
		float darkTorch = AtmosphereLight.luminance(14, 0, 0, 0, 1, dark, 1);
		assertTrue(darkTorch < vanillaTorch * 0.85F, vanillaTorch + " -> " + darkTorch);
		assertEquals(vanillaTorch, AtmosphereLight.luminance(14, 0, 0, 0, 1, dark, 0), 1e-6F);
		assertEquals(0, AtmosphereLight.luminance(0, 0, 0, 0, 0.5F, dark, 1), 1e-6F);
		float floor = AtmosphereLight.luminance(0, 0, 0, 0, 0.5F, AtmosphereLook.vanilla().withLight(1, 1, 0.3F, 0), 1);
		assertTrue(floor > 0.25F, "ambient floor " + floor);
		assertTrue(dark.changesLight() && !dark.changesScreen() && !dark.changesFog());
		assertTrue(AtmosphereLook.VANILLA.isVanilla());
	}

	@Test
	void describeListsEverything() {
		String text = sample().describe();
		for (String expected : List.of("bed hum", "bed drips", "stinger far_call", "/min", "stinger creak",
				"oak_planks within 6", "look: fog #0c0f12 4-40", "sky hidden", "brightness slider 0..0.35",
				"music: song", "transition arrive", "[entry]", "[exit]", "biome ambience silenced")) {
			assertTrue(text.contains(expected), "missing " + expected + " in\n" + text);
		}
	}

	/** Client cost of the pure engine per tick: 8 layers with conditions and 16 stingers. */
	@Test
	void engineTickIsCheap() {
		DynamicAtmosphere atmosphere = DynamicAtmosphere.of();
		for (int i = 0; i < 8; i++) {
			atmosphere = atmosphere.withBed(AmbienceLayer.of("l" + i, "hum", 0.3F).spread(2, 8, 4)
					.when(AmbienceCondition.ALWAYS.dark(7).y(-64, 100).alone(16)));
		}
		for (int i = 0; i < 16; i++) {
			atmosphere = atmosphere.withStinger(AmbienceStinger.of("s" + i, 5, 30, "a", "b", "c").noRepeat(1)
					.echoes(2, 0.3F, 0.5F).when(AmbienceCondition.ALWAYS.dark(7).still(2)));
		}
		AmbienceEngine engine = new AmbienceEngine(atmosphere, 9, 0);
		Probe probe = new Probe();
		AmbienceEngine.Sink sink = firing -> true;
		for (int i = 0; i < 20_000; i++) engine.tick(0.05F, probe, sink);
		long started = System.nanoTime();
		int ticks = 200_000;
		for (int i = 0; i < ticks; i++) engine.tick(0.05F, probe, sink);
		double micros = (System.nanoTime() - started) / 1000.0 / ticks;
		System.out.printf("AmbienceEngine tick (8 layers, 16 stingers): %.3f us%n", micros);
		assertTrue(micros < 20, "tick " + micros + " us");
	}
}
