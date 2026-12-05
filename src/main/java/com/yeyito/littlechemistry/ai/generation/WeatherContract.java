package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/weather.md}: optional invented weather events and sky objects for any result. */
final class WeatherContract {
	static final String PATH = "reference/contracts/weather.md";

	private static final String TEXT = """
			# Optional weather and sky contract

			Any result may bring weather (acid rain, ash fall, a blizzard, a meteor shower, an aurora night, a blood moon, a
			fog bank, a sandstorm) and things in the sky (extra moons, suns, planets, comets, aurora ribbons). Add it only when
			the concept is about weather or the sky: a weather machine, a storm idol, a cursed relic, a celestial crystal. It is
			data plus optional callbacks: `builder.weather(DynamicWeatherSpec.of(event...).withSkyObject(...))`. The server owns
			every running event; all players see the same thing, it survives restarts, and deleting the result ends its events.

			```java
			builder.weather(DynamicWeatherSpec.of(
			        DynamicWeatherEvent.of("acid_rain", "Acid Rain")
			                .lasting(90, 240).natural(0.04F)                  // ~once in 25 days on its own
			                .requiring(DynamicWeatherEvent.Condition.RAIN)    // only turns vanilla rain acidic
			                .withPrecipitation(DynamicPrecipitation.rain(0x9CFF3A).withOpacity(0.8F)
			                        .withGroundParticles("custom:sizzle", 3))
			                .withSky(DynamicSkyTint.none().withSky(0x8FAF3A, 0.6F).withFog(0x9DB04A, 0.7F, 96)
			                        .withClouds(0x7C8F2A, 0.8F, 1))
			                .withLoopSound("hiss", 0.6F)                      // a "loop": true sound of this content
			                .withTickInterval(20)));
			```

			## Events (`DynamicWeatherEvent`, up to 4)

			`of(id, displayName)` is a 1-5 minute overworld event that never starts on its own. Then:
			- `lasting(minSeconds, maxSeconds)` 5-72000; `withFade(seconds)` 0-60 (default 6).
			- `natural(chancePerDay)` 0-1: chance per Minecraft day of starting by itself (0.02 rare, 0.1 every ~10 days, 0.5
			  every other day). Only one natural event at a time per dimension. `at(Time.DAY|NIGHT)` limits natural starts to
			  that half of the day and ends them when it closes; `requiring(Condition.CLEAR|RAIN|THUNDER)` needs that vanilla
			  weather. Both apply only to natural starts.
			- `in(DynamicBiomeFilter.overworld().withBiomes("#minecraft:is_badlands"))` (dimension and biomes; default
			  overworld). Outside it nothing is seen, heard, or called.
			- `withVanilla(Vanilla.CLEAR|RAIN|THUNDER)` sets vanilla weather when it starts everywhere in the overworld.
			- `withPrecipitation(...)`, `withSky(...)`, `withSkyObject(...)` (up to 4), sounds, `withTickInterval(1-200)`,
			  `silent()` (no action-bar announcement of start/end).
			- Sounds: `withLoopSound(sound, volume 0-2)` plays while it is on (a `"loop": true` sound of this content);
			  `withRandomSound(sound, everySeconds, volume)` plays one-shots (thunder cracks, impacts, howls) at random points
			  8-40 blocks away. A sound is this content's sound id, `other_content/id`, or a vanilla id
			  (`minecraft:weather.rain`). Both are muffled under a roof. See `sounds.md` to make them.

			## Precipitation (`DynamicPrecipitation`)

			`rain(color)` fast streaks, `snow(color)` drifting flakes, `particles(particle, perTick)` particles only. Columns
			fall around each player like vanilla rain, only under open sky, and replace vanilla rain/snow there (`overVanilla()`
			draws on top instead). `withDensity(0.05-1)` (1 = vanilla rain), `withSpeed(0.1-4)`, `withWind(-2..2)` (blocks of
			slant per block fallen; blizzard 0.6-1.2), `withWidth(0.25-3)`, `withOpacity(0.05-1)`, `glowing()` (embers),
			`withTexture(DynamicTextureSpec)` (a tileable white-on-transparent strip 8-64 px wide, 16-256 tall; the colour tints
			it). Particles: `withParticles(particle, perTick 0-64, fall 0-2 blocks/tick)` around the camera and
			`withGroundParticles(particle, perTick 0-16)` on exposed ground (splashes, sizzles). A particle is a vanilla name
			(`"white_ash"`, `"ash"`, `"snowflake"`, `"cherry_leaves"`) or `"custom:<id>"` from `particles.md`.

			## Sky, fog, and light (`DynamicSkyTint`)

			Start from `DynamicSkyTint.none()` (all colours 0xRRGGBB, strengths 0-1 where 0 keeps vanilla):
			`withSky(color, strength)`, `withFog(color, strength, distance)` (distance 8-512 blocks where fog hides terrain, 0
			keeps vanilla: fog bank 12-24, sandstorm 24-48, haze 96-160), `withClouds(color, strength, opacity 0-1)`,
			`withStars(brightness 0-1, color)` (1 shows stars by day), `withSun(color, alpha)` (alpha 0 hides the sun),
			`withMoon(color, alpha, scale 0.5-4)` (blood moon: 0xFF2A1A, 1, 1.6), `withLight(multiplier 0.1-1.5, color,
			strength)` (daylight on the world; ash fall 0.4), `withFlashes(color, perMinute 0-30)` (sky flashes).

			## Sky objects (`DynamicSkyObject`)

			Drawn procedurally by a shader (no texture), behind clouds and terrain. Up to 4 per event (shown while it is on) and
			4 permanent ones: `DynamicWeatherSpec.sky(objects...)` or `.withSkyObject(...)`, always shown in
			`withSkyIn("minecraft:overworld", ...)` (the default).
			- `moon(color, size)` cratered body, `sun(color, size)` glowing body, `planet(color, bandColor, size)` banded body
			  (size = angular radius in degrees; vanilla moon ~5, sun ~8; 0.5-40). `withPattern(PLAIN|CRATERS|BANDS|SPOTS|
			  SWIRLS)`, `withSecondary(color)` (pattern colour), `withPhase(0 full .. 0.5 new .. 1 full)`, `withRing(color)`,
			  `withGlow(0-2)` halo.
			- `aurora(lowerColor, upperColor)` curtains across the north (size = height 5-60; `withRate(0.1-4)` ripple speed).
			- `comet(headColor, tailColor, tailLength 5-60)`; `withPhase` turns the tail (0 up, 0.25 left, 0.5 down, 0.75 right).
			- `meteors(color, perMinute 1-120)` streaks radiating from the placement (size = streak length 2-30).
			- Placement `at(elevation -90..90, azimuth 0 north, 90 east, 180 south, 270 west)`; motion `withMotion(FIXED)` stays
			  put, `STARS` turns with the stars, `SUN`/`MOON` ride along with them (placement is then an offset), `orbiting(days)`
			  circles the sky. `visible(ALWAYS|NIGHT|DAY)` (night-only fade with daylight), `withBrightness(0-1.5)`,
			  `withSeed(n)` varies curtains, patterns, and meteors.

			## Local zones and starting events

			`DynamicWeather` (server side, from any behavior; `content` is the owning result's `definition().name()`):
			`start(level, content, eventId, seconds)` everywhere in the level's dimension (0 = the event's own duration, -1 =
			until stopped; starting a running one extends it), `startAt(level, content, eventId, pos, radius 4-256, seconds)`
			a zone around a block (a weather machine), `startAround(entity, content, eventId, radius, seconds)` a zone that
			follows an entity (a storm spirit, a cursed player), `stop(level, content, eventId-or-null)`, `stop(uid)`,
			`isActive(level, content, eventId)`, `intensityAt(level, pos, content, eventId)`. Zones fade over their last 24
			blocks. Admins: `/littlechemistry weather list|events|start <content> <event> [seconds]|zone <content> <event>
			<radius> [seconds]|stop all|stop <content> [event]`.

			## Gameplay (callbacks on `GeneratedBehaviorImpl`)

			`WeatherTickBehavior.weatherTick(context)` every `tickInterval` ticks while an event of this content runs;
			`WeatherExposureBehavior.weatherExposed(context, entity)` for each living entity under open sky in it (near
			players); `WeatherStartedBehavior`/`WeatherEndedBehavior`. `context.id()` is the event id; `intensity()` 0-1 (fades);
			`randomSurface(count, range)` gives random exposed top blocks near players (erode, ignite, freeze, drop ore);
			`exposedPlayers()`, `exposedEntities(Class)`, `affects(pos)`, `exposed(entity)`, `isZone()`, `center()`,
			`radius()`, `ticksLeft()`, `random()`, `stop()`. Keep work small: a few blocks or entities per call.
			Weather tints the whole world's sky and fog; for an effect on a player's own view (camera shake at a meteor impact,
			a sting of colour when acid hits) play a screen effect from a callback with `DynamicScreenFx.play`/`playAround`
			(`screen-fx.md`); it layers over the weather.

			```java
			public void weatherTick(DynamicWeatherContext context) {
			    if (!context.id().equals("acid_rain")) return;
			    for (BlockPos top : context.randomSurface(4, 48)) {             // corrode exposed copper one step
			        BlockState state = context.level().getBlockState(top);
			        WeatheringCopper.getNext(state.getBlock()).ifPresent(next ->
			                context.level().setBlockAndUpdate(top, next.withPropertiesOf(state)));
			    }
			}
			public void weatherExposed(DynamicWeatherContext context, LivingEntity entity) {
			    if (context.random().nextFloat() < context.intensity()) entity.hurtServer(context.level(),
			            context.level().damageSources().magic(), 1);
			}
			```

			A meteor shower that drops ore: a `meteors(...)` object plus a `weatherTick` that picks
			`randomSurface(1, 64)` now and then, plays an impact, makes a small crater, and places the ore. A weather machine
			block calls `DynamicWeather.startAt(level, definition.name(), "fog_bank", pos, 48, 120)` on use.

			`verify` checks limits, sounds (loop sounds must be `"loop": true`), particles, biomes, and dimensions, and that
			each event does something. `preview` renders `weather-<event>.png` (360-degree sky by day and night, fog,
			precipitation, sky objects, and the vanilla sky to compare) and `weather-sky.png`; Read them.
			""";

	private WeatherContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.weather() + "\n");
	}
}
