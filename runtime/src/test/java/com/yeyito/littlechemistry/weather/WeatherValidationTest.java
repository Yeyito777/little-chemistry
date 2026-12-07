package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherValidationTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static GeneratedContentSpec item(DynamicWeatherSpec weather) {
		DynamicTextureSpec icon = new DynamicTextureSpec(List.of("00000000", "40C040FF"),
				Stream.generate(() -> "0000011111100000").limit(16).toList());
		return GeneratedContentBuilder.create().texture(icon).item(DynamicItemProperties.DEFAULT)
				.rarity(DynamicRarity.COMMON).description("Test.").weather(weather)
				.build(DynamicBehaviorSource.completeLegacySource(null));
	}

	private static List<String> problems(GeneratedContentSpec content, String behavior) {
		return ValidationProblems.collect(() -> {
			WeatherValidation.validate(content, behavior, null);
			return null;
		}).problems();
	}

	@Test
	void reportsMissingSoundsParticlesAndUselessEvents() {
		GeneratedContentSpec content = item(DynamicWeatherSpec.of(
				DynamicWeatherEvent.of("hum", "Hum").withLoopSound("not_mine", 1),
				DynamicWeatherEvent.of("glow", "Glow").withPrecipitation(DynamicPrecipitation.particles("custom:spark", 4)),
				DynamicWeatherEvent.of("nothing", "Nothing").at(DynamicWeatherEvent.Time.NIGHT),
				DynamicWeatherEvent.of("rain", "Rain").withLoopSound("minecraft:weather.rain", 1)
						.withRandomSound("minecraft:not.a.sound", 5, 1)));
		List<String> problems = problems(content, "");
		assertTrue(problems.stream().anyMatch(p -> p.contains("no sound \"not_mine\"")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("no custom particle \"spark\"")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("nothing does nothing")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("time window")), problems::toString);
		assertTrue(problems.stream().anyMatch(p -> p.contains("unknown vanilla sound minecraft:not.a.sound")), problems::toString);
		assertEquals(5, problems.size(), problems::toString);
	}

	@Test
	void weatherReachesTheCommittedDefinitionAndTheCatalog() throws Exception {
		DynamicWeatherSpec weather = DynamicWeatherSpecTest.acidAndAurora();
		var definition = com.yeyito.littlechemistry.content.GeneratedDefinitions.check(
				com.yeyito.littlechemistry.content.DynamicContentType.ITEM, null, "Storm Flask", item(weather), List.of());
		assertEquals(weather, definition.weather());
		byte[] encoded = com.yeyito.littlechemistry.content.DynamicContentJson.encode(java.util.UUID.randomUUID(), 1,
				List.of(definition));
		var decoded = com.yeyito.littlechemistry.content.DynamicContentJson.decode(encoded).definitions().getFirst();
		assertEquals(weather, decoded.weather());
		assertEquals(definition, decoded.withBehaviorSource(definition.behaviorSource()));
	}

	@Test
	void callbacksNeedEvents() {
		String behavior = """
				final class GeneratedBehaviorImpl implements WeatherTickBehavior {
				    public void weatherTick(DynamicWeatherContext context) {}
				}
				""";
		GeneratedContentSpec none = item(null);
		assertTrue(problems(none, behavior).stream().anyMatch(p -> p.contains("Weather callbacks")));
		GeneratedContentSpec sky = item(DynamicWeatherSpec.sky(DynamicSkyObject.moon(0xFFFFFF, 4)));
		assertTrue(problems(sky, "").isEmpty());
	}
}
