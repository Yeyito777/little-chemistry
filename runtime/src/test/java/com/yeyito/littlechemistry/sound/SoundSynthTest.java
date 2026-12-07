package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundSynthTest {
	private static final Path OUTPUT = Path.of("build", "sound-previews");

	static String resource(String name) throws IOException {
		try (InputStream input = SoundSynthTest.class.getResourceAsStream("/little_chemistry/sounds/" + name)) {
			if (input == null) throw new IOException("Missing test sound " + name);
			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static SoundAnalysis.Report renderAndWrite(DynamicSound sound) throws IOException {
		SoundPreview.Result result = SoundPreview.write(sound, OUTPUT);
		Files.writeString(OUTPUT.resolve("sound_" + sound.id() + ".txt"), result.text());
		return SoundAnalysis.analyze(SoundSynth.render(sound.recipe()), sound.recipe().loop());
	}

	@Test
	void musicBoxPlaysItsMelody() throws IOException {
		DynamicSound sound = DynamicSound.parse(resource("music_box.json"));
		assertEquals("record", sound.category());
		assertEquals(64F, sound.range());
		assertEquals(List.of(DynamicSoundRole.JUKEBOX), sound.roles());
		SoundAnalysis.Report report = renderAndWrite(sound);
		assertEquals(8.5, report.seconds(), 0.001);
		assertTrue(report.peakDb() > -1.5 && report.peakDb() < 0, report.text());
		assertTrue(!report.pitches().isEmpty(), report.text());
		assertTrue(report.onsets().size() >= 10, report.text());
		// The melody voice alone starts on E6.
		SoundAnalysis.Report tines = SoundAnalysis.analyze(SoundSynth.renderStems(sound.recipe())[0], false);
		assertEquals("E6", NoteSequence.noteName(tines.pitches().getFirst().frequency()), tines.text());
	}

	@Test
	void steamLoopIsSeamless() throws IOException {
		DynamicSound sound = DynamicSound.parse(resource("steam_loop.json"));
		assertTrue(sound.recipe().loop());
		assertEquals("running", sound.when());
		SoundAnalysis.Report report = renderAndWrite(sound);
		assertTrue(report.seamJump() < 4, report.text());
		assertTrue(report.onsets().size() >= 2, report.text());
	}

	@Test
	void creatureCallIsPitched() throws IOException {
		DynamicSound sound = DynamicSound.parse(resource("creature_call.json"));
		SoundAnalysis.Report report = renderAndWrite(sound);
		assertTrue(report.pitchedShare() > 0.3, report.text());
		assertTrue(report.centroidHz() > 500 && report.centroidHz() < 4000, report.text());
	}

	@Test
	void renderingIsDeterministicAndHashIgnoresMetadata() throws IOException {
		String json = resource("creature_call.json");
		DynamicSound first = DynamicSound.parse(json);
		DynamicSound renamed = DynamicSound.parse(json.replace("Glimmerfox trills", "Something else"));
		assertEquals(first.hash(), renamed.hash());
		assertEquals(first.hash(), DynamicSound.decode(first.encode()).hash());
		assertEquals(first.encode(), DynamicSound.decode(first.encode()).encode());
		float[] a = SoundSynth.render(first.recipe());
		float[] b = SoundSynth.render(renamed.recipe());
		assertTrue(java.util.Arrays.equals(a, b));
		DynamicSound louder = DynamicSound.parse(json.replace("\"gain\": 0.9", "\"gain\": 0.8"));
		assertNotEquals(first.hash(), louder.hash());
	}

	@Test
	void errorsNameThePath() {
		IllegalArgumentException typo = assertThrows(IllegalArgumentException.class, () -> DynamicSound.parse("""
				{"id": "x", "subtitle": "X", "duration": 1, "voices": [{"wave": "sine", "freq": 440,
				 "filter": {"type": "lowpass", "cuttoff": 100}}]}"""));
		assertTrue(typo.getMessage().contains("voices[0].filter: unknown field 'cuttoff'"), typo.getMessage());
		IllegalArgumentException range = assertThrows(IllegalArgumentException.class, () -> DynamicSound.parse("""
				{"id": "x", "subtitle": "X", "duration": 1, "voices": [{"wave": "sine", "freq": 44000}]}"""));
		assertTrue(range.getMessage().contains("voices[0].freq is 44000"), range.getMessage());
		IllegalArgumentException note = assertThrows(IllegalArgumentException.class, () -> DynamicSound.parse("""
				{"id": "x", "subtitle": "X", "duration": 1, "voices": [{"wave": "sine", "notes": "C4 H4"}]}"""));
		assertTrue(note.getMessage().contains("token 2 'H4'"), note.getMessage());
		IllegalArgumentException tooLong = assertThrows(IllegalArgumentException.class, () -> DynamicSound.parse("""
				{"id": "x", "subtitle": "X", "duration": 40, "voices": [{"wave": "sine", "freq": 100}]}"""));
		assertTrue(tooLong.getMessage().contains("limit is 30 s"), tooLong.getMessage());
		IllegalArgumentException loopRole = assertThrows(IllegalArgumentException.class, () -> DynamicSound.parse("""
				{"id": "x", "subtitle": "X", "roles": ["block.loop"], "duration": 1,
				 "voices": [{"wave": "sine", "freq": 100}]}"""));
		assertTrue(loopRole.getMessage().contains("\"loop\": true"), loopRole.getMessage());
		IllegalArgumentException silent = assertThrows(IllegalArgumentException.class, () -> SoundSynth.render(
				DynamicSound.parse("""
						{"id": "x", "subtitle": "X", "duration": 1, "voices": [{"wave": "sine", "freq": 100, "gain": 0}]}
						""").recipe()));
		assertTrue(silent.getMessage().contains("silence"), silent.getMessage());
	}

	@Test
	void libraryChecksRolesAgainstTheContent() throws IOException {
		DynamicSound loop = DynamicSound.parse(resource("steam_loop.json"));
		DynamicSound call = DynamicSound.parse(resource("creature_call.json"));
		DynamicSound.validateLibrary(List.of(loop), DynamicContentType.BLOCK, false, false);
		IllegalArgumentException wrongKind = assertThrows(IllegalArgumentException.class,
				() -> DynamicSound.validateLibrary(List.of(call), DynamicContentType.BLOCK, false, false));
		assertTrue(wrongKind.getMessage().contains("entity.ambient is for entity content"), wrongKind.getMessage());
		IllegalArgumentException duplicate = assertThrows(IllegalArgumentException.class,
				() -> DynamicSound.validateLibrary(List.of(call, call), DynamicContentType.ENTITY, false, false));
		assertTrue(duplicate.getMessage().contains("share the id"), duplicate.getMessage());
	}

	@Test
	void threeMinuteSongStaysWithinBudget() {
		StringBuilder melody = new StringBuilder();
		String[] bar = {"C5", "E5", "G5", "E5", "D5", "F5", "A5", "F5"};
		for (int i = 0; i < 180; i++) melody.append(bar[i % bar.length]).append(":2 ");
		String json = """
				{"id": "song", "subtitle": "A long song", "category": "music", "duration": 180,
				 "reverb": {"room": 0.5, "mix": 0.2},
				 "voices": [
				  {"wave": "harmonics", "harmonics": [1, 0.5, 0.3, 0.2, 0.1], "tempo": 120, "notes": "%s",
				   "env": {"attack": 0.01, "decay": 0.3, "sustain": 0.5, "release": 0.4}, "vibrato": {"rate": 5, "depth": 0.1}},
				  {"wave": "saw", "filter": {"type": "lowpass", "cutoff": 600}, "tempo": 120, "notes": "%s", "transpose": -24},
				  {"wave": "noise", "filter": {"type": "highpass", "cutoff": 6000}, "env": {"attack": 0.001, "decay": 0.05,
				   "sustain": 0, "release": 0.02}, "repeat": {"every": 0.25, "count": 720}}
				 ]}""".formatted(melody, melody);
		DynamicSound song = DynamicSound.parse(json);
		assertTrue(song.recipe().cost() < SoundRecipe.MAX_COST, SoundSynth.describeCost(song.recipe()));
		long started = System.nanoTime();
		float[] samples = SoundSynth.render(song.recipe());
		long millis = (System.nanoTime() - started) / 1_000_000;
		assertEquals(180 * SoundRecipe.SAMPLE_RATE, samples.length);
		System.out.println("180 s song rendered in " + millis + " ms, cost " + SoundSynth.describeCost(song.recipe()));
	}
}
