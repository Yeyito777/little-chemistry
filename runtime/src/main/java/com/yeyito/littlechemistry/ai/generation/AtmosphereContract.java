package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/atmosphere.md}: how a realm sounds and looks as a whole (sound beds, stingers, look). */
final class AtmosphereContract {
	static final String PATH = "reference/contracts/atmosphere.md";

	private static final String TEXT = """
			# Optional realm atmosphere contract

			A realm (`dimension.md`) may have an atmosphere: what the whole dimension sounds and looks like to someone
			standing in it. Use it when the place has a mood: a humming void, a dripping cave, a misty bog, a silent white
			expanse, a place where something is following you. Everything is optional; leave out what vanilla already does
			well. It all runs on each player's client (no server cost) and goes live with the realm. The types are in
			`com.yeyito.littlechemistry.ambience` (import `com.yeyito.littlechemistry.ambience.*`).

			```java
			builder.dimension(DynamicDimensionSpec.realm(DynamicRealmTerrain.caves())
			        .withSky(DynamicRealmSky.enclosed(0.15F))
			        .withBiome(DynamicRealmBiome.of("hollow").withSky(0x101418, 0x0c0f12))
			        .withAtmosphere(DynamicAtmosphere.of()
			                .withBed(AmbienceLayer.of("hum", "hum", 0.45F).spread(2, 6, 4),
			                        AmbienceLayer.of("drips", "drips", 0.3F).when(AmbienceCondition.ALWAYS.y(-64, 20)))
			                .withStinger(AmbienceStinger.of("far_call", 45, 120, "call_a", "call_b", "call_c")
			                        .at(AmbienceStinger.Placement.AROUND, 30, 60).chance(0.6F).noRepeat(1)
			                        .when(AmbienceCondition.ALWAYS.dark(6).alone(32).after(20))
			                        .duck(0.4F, 4).echoes(2, 0.35F, 0.45F).cooldown(20),
			                        AmbienceStinger.of("creak", 25, 70, "creak").at(AmbienceStinger.Placement.BEHIND, 4, 8)
			                        .when(AmbienceCondition.ALWAYS.still(6)))
			                .withLook(AtmosphereLook.vanilla().withFog(0x0c0f12, 4, 40).withSkyHidden()
			                        .withLight(0.3F, 0.8F, 0.02F, 0.03F).withGamma(0, 0.35F)
			                        .withVignette(0.45F, 0x000000).withGrain(0.25F).withGrade(0.75F, 1.1F, 0))
			                .withMusic(AtmosphereMusic.SILENCE)
			                .withoutVanillaAmbience()
			                .withTransition(AtmosphereTransition.fadeFrom("arrive", 0xFF000000, 2.5F).withHold(0.5F)
			                        .withSound("arrive_swell", 0.8F, 1).withBedDelay(2), true, false)));
			```

			Sound references (beds, stingers, music, transitions): a short id is one of THIS result's own synthesized
			sounds (`sounds.md`: `sounds/<id>.json`; a bed layer's sound needs `"loop": true`; give ambience sounds category
			`ambient`), `other_content/sound` another invention's, or a namespaced event `minecraft:ambient.cave`,
			`minecraft:ambient.basalt_deltas.loop`, `minecraft:block.sculk_sensor.clicking`, `minecraft:music.end` ...
			Synthesized sounds sound most like the place; drones, pads, wind, and noise beds loop well (up to 30 s). A bed
			loops for as long as anyone stays, so fix any loop-seam click `preview` reports on its sound (vibrato drifts the
			phase at the seam: detune a second voice instead).

			- Beds (`AmbienceLayer.of(id, sound, gain 0-1)`, up to 8, 16 emitters in all): looping layers heard together.
			  `.spread(emitters 1-4, distance 2-32, drift deg/s 0-90)` places copies around the listener that pan as they
			  turn (width, space); without it the layer sits centred in the head. `.when(condition)` fades it in while the
			  condition holds and out after, over `.withFade(0.1-30 s)` (default 3), so beds cross-fade between depths,
			  biomes, darkness, stillness. `.withPitch(0.5-2)`, `.scaledBy(valueKey)` (gain follows a value, below).
			- Stingers (`AmbienceStinger.of(id, minSeconds, maxSeconds, sounds...)`, up to 16, 1-8 sounds each): a timer
			  waits a random interval; when due and the condition holds it fires with `.chance(0.01-1)` (else the timer
			  restarts); a false condition retries within seconds. `.at(Placement, minBlocks, maxBlocks)`: `AROUND`
			  (random direction, default 16-48), `BEHIND` (behind the player's view), `ABOVE`, `BELOW`, `HEAD` (no
			  direction); `.atBlock(radius 1-16, blocks...)` sounds from a random matching block (no match: waits). Further
			  is quieter (half at 16 blocks, a quarter at 48). `.volume(min, max)`, `.pitch(min, max)`,
			  `.noRepeat(lastN 0-7)` (never the same sound twice in a row), `.cooldown(s)` (no stinger at all for that long
			  after it), `.duck(0-1, seconds)` (beds and music dip under it), `.echoes(0-4, delay, decay)` (quieter
			  copies from other directions: a huge space). Rare is scary: one every 1-3 minutes beats one every 10 s.
			- Conditions (`AmbienceCondition.ALWAYS` then chain; all must hold): `.dark(maxLight 0-15)`,
			  `.lit(minLight)`, `.y(min, max)`, `.alone(radius)` (no other player near), `.moving()`, `.still(seconds)`,
			  `.after(seconds in the dimension)`, `.before(seconds)`, `.inBiome(ids...)` (this realm's biome ids),
			  `.near(radius 1-16, blocks...)` (ids, `#tags`, `content:<name>`), `.openSky()`, `.covered()`,
			  `.time(from, to)` (day time 0-23999, wraps), `.value(key, min, max)`.
			- Values: behavior or a host mod sets per-player numbers with `Atmospheres.setValue(player, "key", v)`
			  (session only, 0 until set); conditions and `scaledBy` read them (a fear level, being in a special room).
			  `Atmospheres.stinger(player, id)` fires a stinger now; `Atmospheres.transition(player, id)` plays one.
			- Look (`AtmosphereLook.vanilla()` then chain; fades in on arrival over `.withFade(0-20 s)`, default 2):
			  `.withFog(rgb, start, end)` (fog only comes nearer than vanilla; thick: start 0, end 16-48),
			  `.withSkyHidden()` (sky becomes the fog colour, no sun/moon/stars/clouds) or `.withSkyColor(rgb)`,
			  `.withClouds(false)`, `.withLight(skyLight 0-1, blockLight 0-2, ambient floor 0-1 or -1, crush 0-0.5)`
			  (crush subtracts from every lit pixel, glowing blocks included: 0.02-0.08 is plenty),
			  `.withGamma(min, max)` (clamps the players' Brightness slider 0 Moody..1 Bright; a dark place 0..0.3),
			  `.withTint(argb, alpha <= 0x80)`, `.withVignette(0-1, rgb)`, `.withGrain(0-1)`,
			  `.withGrade(saturation 0-2, contrast 0.5-2, brightness -0.5..0.5)`. Keep it playable: fully black is not scary.
			- `.withMusic(AtmosphereMusic.of(sound).withDelay(min, max s).withVolume(0-1))`, `AtmosphereMusic.SILENCE`
			  (music fades out on arrival), or `AtmosphereMusic.quieter(v)`; leave it out for the game's music.
			- `.withoutVanillaAmbience()` mutes the biome's own ambient loop and cave "mood" noises so only your bed plays.
			- `.withTransition(AtmosphereTransition.fadeFrom(id, argb, seconds), entry, exit)`: the view fades in from
			  a colour (`.withHold(s)` first), `.withSound(ref, volume, pitch)`, `.withFx("content/effect")` (a screen
			  effect, `effects.md`), `.withBedDelay(s)` (the bed waits). `entry` plays on arrival, `exit` on leaving for a
			  place without its own entry. Realm exits may name one of the destination's transitions.
			- `.withVolume(0-1)` scales beds and stingers together.

			`verify` checks every sound (own ids exist, bed sounds loop), block, biome id, transition effect, and range.
			`preview` writes `atmosphere.wav` + `atmosphere-audio.png` (40 s of the bed with stingers as the engine mixes
			them, conditions taken as met, vanilla sounds silent there), a stinger timeline with counts, and
			`atmosphere-look.png` (fog over distance, the lightmap by day and night, the screen grade, vanilla beside the
			look); a stinger too rare to fire in 40 s is auditioned once, marked in the timeline. Read them for balance: the
			bed sits under everything, stingers poke through.
			""";

	private AtmosphereContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.atmosphere() + "\n");
	}
}
