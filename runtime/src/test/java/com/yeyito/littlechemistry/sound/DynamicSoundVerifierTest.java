package com.yeyito.littlechemistry.sound;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicSoundVerifierTest {
	private static final String BEHAVIOR = """
			public final class GeneratedBehaviorImpl {
			    void tick(Object level, Object pos, Object definition, boolean on) {
			        if (on) DynamicSounds.loop(level, pos, definition, "running", 1.0F, 1.0F);
			        else com.yeyito.littlechemistry.sound.DynamicSounds.stopLoop(level, pos, definition, "running");
			        DynamicSounds.play(level, pos, definition, "minecraft:block.anvil.land", 1.0F, 1.0F);
			    }
			}
			""";

	@Test
	void findsTheFirstLiteralOfEachCall() {
		assertEquals(List.of("running", "running", "minecraft:block.anvil.land"),
				DynamicSoundVerifier.referencedSounds(BEHAVIOR));
	}

	@Test
	void acceptsDefinedSoundsAndReportsMissingOnes() throws IOException {
		DynamicSound steam = DynamicSound.parse(SoundSynthTest.resource("steam_loop.json"));
		assertDoesNotThrow(() -> DynamicSoundVerifier.verify(List.of(steam), BEHAVIOR));
		IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
				() -> DynamicSoundVerifier.verify(List.of(), BEHAVIOR));
		assertTrue(missing.getMessage().contains("\"running\"") && missing.getMessage().contains("no sounds"),
				missing.getMessage());
	}

	@Test
	void reportsSilentRecipes() {
		DynamicSound silent = DynamicSound.parse("""
				{"id": "hush", "subtitle": "Nothing", "duration": 1,
				 "voices": [{"wave": "sine", "freq": 440, "gain": 0}]}
				""");
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
				() -> DynamicSoundVerifier.verify(List.of(silent), ""));
		assertTrue(failure.getMessage().contains("hush") && failure.getMessage().contains("silence"),
				failure.getMessage());
	}
}
