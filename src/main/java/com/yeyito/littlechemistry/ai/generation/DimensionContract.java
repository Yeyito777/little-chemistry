package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/dimension.md}: an invented dimension (a realm) that any result may open. */
final class DimensionContract {
	static final String PATH = "reference/contracts/dimension.md";

	private static final String TEXT = """
			# Optional invented-dimension contract (realms)

			Any result may open a whole new dimension, a realm, when the concept is a way into another world: a portal
			frame block, a key or charm, a gate, a seed of a pocket world. Its id is `little_chemistry:<result id>`. It goes
			live the moment the result is committed (no restart or reload, for every player), is saved with the world, and
			when the result is deleted everyone inside is sent home and the realm's files are archived. A world holds up to
			1024 realms of any kind. Everything is data: `builder.dimension(DynamicDimensionSpec.realm(...)...)`.

			```java
			builder.dimension(DynamicDimensionSpec.realm(DynamicRealmTerrain.caves()
			                .withStone("minecraft:calcite").withDeep("minecraft:amethyst_block")
			                .withFluid("minecraft:water").withSeaLevel(-20))
			        .withSky(DynamicRealmSky.enclosed(0.25F))
			        .withBiome(DynamicRealmBiome.of("geode_halls").withWeight(3)
			                .withSurface("minecraft:amethyst_block", "minecraft:calcite")
			                .withSky(0x2a1240, 0x6b3fa0).withWater(0x9f6bff, 0x2a0b4d).withFogDistance(48)
			                .withParticles("minecraft:end_rod", 0.004F)
			                .withSounds("minecraft:ambient.crimson_forest.loop", "minecraft:music.overworld.deep_dark"))
			        .withMob(DynamicRealmMob.of("minecraft:allay", 10, 1, 2), DynamicRealmMob.of("content:shard_wisp", 20, 1, 3))
			        .withFeature(DynamicRealmFeature.patch("minecraft:amethyst_cluster",
			                DynamicPlantPatch.caveFloor(-64, 120, 4, 24, 5)))
			        .withPortal(DynamicRealmPortal.of("self", "minecraft:amethyst_shard").withColor(0xb070ff)
			                .withParticle("minecraft:end_rod").withSound("minecraft:block.amethyst_block.resonate")));
			```

			- Terrain (`DynamicRealmTerrain`): `normal()` (overworld-like), `amplified()`, `floatingIslands()` (islands in
			  open sky, nothing below), `caves()` (rock with winding caves under a rock ceiling), `caverns()` (huge open
			  halls over a fluid sea, nether-like), `ocean()` (sea level 118 drowns all but peaks), `voidIslands()` (End-like
			  islands in a void), `voidWorld()` (nothing: travellers arrive on a platform), `flat("minecraft:bedrock",
			  "minecraft:stone*40", "minecraft:grass_block")` (layers bottom to top), `generated("ClassName")` (every chunk
			  from your own Java generator: rooms, halls, mazes, whole game levels; read `levelgen.md`). Then `withStone(block)` (the bulk rock),
			  `withDeep(block)` (rock below y 0), `withFluid(block)` (`minecraft:water`, `minecraft:lava`, `minecraft:air`
			  for none, or a generated fluid's `content:<bucket>`/`self`), `withSeaLevel(-64..300)`, `withBedrock(floor,
			  roof)`. Heights are y -64..320 for every style. `caves()` and `caverns()` need `DynamicRealmSky.enclosed(...)`.
			- Terrain blocks (stone, deep, fluid, biome top/filler, flat layers) are written into every chunk, so they are
			  vanilla blocks or generated `full_cube` blocks with a natural form (a worldgen ore or patch rule, see
			  `worldgen.md`). The platform, portal frame, and features may be any generated block.
			- Biomes (1-4, `DynamicRealmBiome.of(id)`; they share the land in patches by `withWeight(1-100)`):
			  `withSurface(top, filler)` (default grass/dirt; every floor gets the top, underwater floors the filler),
			  `withSky(sky, fog)` RGB, `withWater(water, underwaterFog)`, `withPlants(grass, leaves)` (-1 = vanilla),
			  `withClouds(argb)` (alpha 0 = none), `withFogDistance(8-1024)` (a misty realm 24-64), `withParticles(id,
			  0.0001-0.05)` (ambient drift: end_rod, white_ash, ash, spore_blossom_air, crimson_spore, warped_spore, glow,
			  falling_obsidian_tear ...; a shimmer is 0.002, thick ash 0.03), `withClimate(-1..2, rainOrSnow)`,
			  `withSounds(loop, music)` (sound event ids or null).
			- Sky (`DynamicRealmSky.open()` or `.enclosed(ambientLight 0-1)`): `withFixedTime(0-23999)` (6000 noon, 13000
			  dusk, 18000 midnight) or `withDayMinutes(2-240)`, `withSkybox(DynamicSkybox.OVERWORLD|END|NONE)`,
			  `withAmbientLight(0-1)` (light everywhere; enclosed realms need some, 0.1-0.4), `withCloudHeight(y)`.
			- `withGravity(0.1-3)` scales gravity for every living thing there (moon-like 0.3, heavy 1.6).
			- `withMob(DynamicRealmMob.of(entity, weight 1-100, minGroup, maxGroup))`: up to 8, vanilla ids, `self`, or
			  `content:<generated entity>`. A realm has no other mobs.
			- `withFeature(DynamicRealmFeature.ore(block, DynamicOreVein...))` / `.patch(block, DynamicPlantPatch...)` (up
			  to 6): the worldgen rules of `worldgen.md`, placed only in this realm. An ore at the default replace list
			  replaces the realm's stone and deep rock; a patch also grows on the realm's top, filler, and stone.
			- `withPortal(DynamicRealmPortal.of(frameBlock, activationItem))`: build an upright rectangle of the frame
			  (inside 1x2 to 21x21, corners optional) and use the activation item on it; it fills with a portal tinted
			  `withColor(rgb)`, with `withParticle(id)`, `withSound(id)`, `withDelay(0-200 ticks)`, and
			  `consumingActivation()`. Entering it leads to the realm, where a return portal of the same frame is built
			  beside the arrival and leads back to where the traveller left. A portal is optional.
			- `withPlatform(block)`: what a safe arrival platform is made of when nowhere is standable (void, ocean, solid rock).
			- `withArrival(DynamicRealmArrival...)`: where travellers land when nothing else says: `safe()` (default, safe
			  ground near x/z 0), `safe(x, z)`, `point(tag)` (the terrain's own arrival points, else safe ground),
			  `fixed(x, y, z)`, `random(x, z, radius)`, `spawn()`; then `.withRadius(r)`, `.facing(yaw)`,
			  `.withSound(id)`, `.withEffect(name)` (an atmosphere transition name, if the realm has one).
			- `withRules(DynamicRealmRules.VANILLA...)` (all optional, vanilla when unset): `.noBuilding()`,
			  `.onlyBreak(blocks...)` / `.onlyPlace(blocks...)` (ids, `#tags`, `content:<name>`, `generated`),
			  `.withGamemode("adventure", restoreOnLeave)`, `.respawnHere(arrival or null)` / `.respawnAtWorldSpawn()` /
			  `.respawnAt(levelId, arrival)`, `.withWeather("clear"|"rain"|"thunder")`, `.withSetSpawn(false)` (no beds or
			  anchors), `.withFallDamage(0-10)`, `.withHunger(false)`, `.keepInventory(true)`, `.mobGriefing(false)`,
			  `.pvp(false)`, `.naturalRegen(false)`, `.withGameRule(id, value)` (any vanilla game rule, only here).
			  Creative players ignore the building rules.
			- `withLink(RealmLink.of(id, from, exit, to, arrival)...)` (up to 64): ways in and out besides the portal.
			  `from`/`to` are `self`, a realm id, or `minecraft:overworld`/`the_nether`/`the_end`; one end is `self`.
			  Exits (`RealmExit`): `portal(DynamicRealmPortal)` (a frame, as above; tinted like the realm's own portal), `enter(x1,y1,z1, x2,y2,z2)` (walk
			  into a box: a doorway), `touch(box)` (walk into a solid wall/floor), `use(box)` (right-click a block there:
			  a door, a bed), `below(y)` (fall through the floor), `above(y)`, `timer(ticks)` (after that long there),
			  `api()` (only `Realms.travelLink`); `.after(ticks)` makes a box exit need that long inside. Arrivals as
			  above plus `relative(scale)` (x/z times scale, like the nether's 8) and `returnPoint()` (where they came
			  from). `.twoWay(backExit, backArrival)` adds the way back, an exit in the destination (null: a portal link
			  builds its return portal, other links go back only by `Realms.travelLink(entity, id + "#back")`); the back
			  arrival defaults to `returnPoint()`.
			  `.when(RealmCondition.ALWAYS.whileSneaking(true).holding(item, consume).withTag(tag).withChance(0-1)
			  .withCooldown(ticks).forEntities(true))` gates it (`forEntities`: mobs and items use enter/touch exits too; other
			  exits are for players). Players arrive settled: they do not bounce back
			  through the exit they arrive in until they step out of it.
			- Weather (`weather.md`) can be the realm's own: `builder.weather(...)` events
			  `.in(DynamicBiomeFilter.dimension("little_chemistry:<result id>"))` and sky objects
			  `.withSkyIn("little_chemistry:<result id>")`. Without them a realm shares the overworld's rain and thunder.
			- `withAtmosphere(DynamicAtmosphere...)`: what the realm sounds and looks like as a whole (looping sound beds,
			  rare distant noises, fog/darkness/screen look, music or silence, arrival fade): `atmosphere.md`.
			- Behaviors travel with `DynamicDimensions.travel(player, context.definition())` (to this realm, or home from
			  it), `Realms.travel(entity, "<realm or level id>")` (by the level's arrival) or `Realms.travel(entity, id,
			  DynamicRealmArrival...)`, `Realms.travelLink(entity, "<realm id>/<link id>")`, `Realms.returnHome(entity)`,
			  and `DynamicDimensions.isRealm(level)` / `realmOf(level)`.
			- Realms without a result: a behavior may make (and delete) standalone realms at run time with
			  `Realms.create(server, "<new id>", DynamicDimensionSpec.realm(...)...)` / `Realms.delete(server, id)` (a
			  maze that spawns rooms, a dungeon per player); `Realms.link(server, RealmLink...)` joins any two levels.
			  They are saved with the world; `self` means nothing in them, name blocks and items directly.

			`verify` resolves every block, fluid, particle, sound, and entity, builds the dimension type and biomes with
			the game's codecs, and checks that a realm slot is free. `preview` adds `dimension-terrain.png` (a cross-section
			from the style's real noise painted with your blocks), `dimension-sky.png` (each biome's sky by day and night,
			fog, water, plants, ambience), and `dimension-map.png` (biome map with shares and the portal); Read them.
			""";

	private DimensionContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.dimension() + "\n");
	}
}
