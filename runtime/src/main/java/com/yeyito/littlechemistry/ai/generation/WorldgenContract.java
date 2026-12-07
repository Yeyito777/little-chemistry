package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/worldgen.md}: optional natural occurrence of any block or entity result. */
final class WorldgenContract {
	static final String PATH = "reference/contracts/worldgen.md";

	private static final String TEXT = """
			# Optional natural-occurrence contract (worldgen)

			A block or entity may also occur in the world on its own: ore veins, scattered patches (flowers, mushrooms,
			crystals, rocks), plants that grow through stages, small structures, and natural mob spawning. Add it when the
			concept is something that would be found in nature or ruins (a mineral, a wild herb, a cave creature, a
			shrine), or is a plant that grows: a crafted seed, sapling, or mushroom may use growth alone, with no wild
			patches. A crafted machine or tool should not litter the world. Everything is data:
			`builder.worldgen(DynamicWorldgenSpec.natural().withOre(...).withPatch(...)...)`. It applies to chunks generated
			after the result is committed (no reload); existing terrain is never changed, and deleting the result stops it.

			```java
			builder.worldgen(DynamicWorldgenSpec.natural()
			        .withOre(DynamicOreVein.stone(-48, 24, 6, 2.5F).withTriangle())          // y range, size, veins/chunk
			        .withDeepslateTexture(DynamicTextureSpec.fromPng("textures/<id>/deep.png"))
			        .withExperience(1, 4));
			```

			Blocks with shape `full_cube` (ores, rocks, moss) or `cross` (flowers, crops, mushrooms) appear as their natural
			form: a real terrain block drawn by chunk meshing, with the block's own textures, drops, hardness, tool, sound,
			and light, so thousands cost nothing per frame. Placing the item still places the ordinary block (a growing
			plant's item plants it at stage 0). Other shapes are placed as ordinary generated blocks: a static custom model
			is baked into chunk meshes too, but each placed block is a block entity and its meshing grows with its element
			count, so their patches may add up to 48 model elements per chunk (at most 12 blocks; a 6-element table 8, a
			1-element pebble 12). Blocks drawn or run every frame (a rig, glow layers, a visible tank, parts outside the
			cell, a `blockTick` behavior) stay at 3 per chunk and 64 per structure.

			- Ore veins (`full_cube` blocks; up to 4 rules): `DynamicOreVein.stone|nether|end(minY, maxY, size, veinsPerChunk)`,
			  then `withTriangle()` (cluster mid-range), `withReplaces("minecraft:granite", "#minecraft:...")`,
			  `withAirExposure(0..1)`, `withBiomes(...)`. Size 1-32 blocks, veinsPerChunk 0.01-24 (fractions are chances);
			  size x veins at most 240. Vanilla (size x veins): coal 17 x 30, iron 9 x 10, gold 9 x 4, diamond 4 x 7 below y
			  16. A rare mineral is 3-6 x 0.5-3. `withDeepslateTexture` draws the deepslate/tuff variant
			  (default: a darker copy of the side); `withExperience(min, max)` is dropped when mined without Silk Touch.
			- Patches (up to 4): `DynamicPlantPatch.surface(patchesPerChunk, tries, spread)`, `.underwater(...)`,
			  `.caveFloor(minY, maxY, ...)`, `.caveCeiling(minY, maxY, ...)` (full cubes only), then `withOn(blocks...)` (what
			  it sits on; defaults dirt/grass, sea floor, cave rock), `withHeight`, `withRandomStage()`, `withBiomes`. A patch
			  makes `tries` attempts within `spread` (0-7) blocks; patchesPerChunk x tries is the most it adds per chunk
			  (128 for natural forms). Vanilla plains flowers are about one 64-try patch per chunk; a rare herb is 0.1-0.3 x 6-12.
			- Growth (`cross` blocks): `withGrowth(DynamicGrowthSpec.of(youngStages, minutesPerStage))`, 1-7 younger 16x16
			  stage textures with binary alpha (seedling first); the block's own cross texture is the mature stage. Average
			  minutes per stage 1.2-120 (wheat ~5). `withLight(0-15)`, `withSoil(blocks...)` (default farmland and dirt),
			  `withoutBonemeal()`, `growsInto("<structure id>")` (a sapling: when mature it may grow into one of this spec's
			  SURFACE structures if there is room). Young stages drop the item (the seed); mature drops the drop table.
			- Trees (a sapling): `growsIntoTree(DynamicTreeSpec.of("minecraft:oak_log", leavesTexture))` grows a tree with its
			  own leaves when mature (random ticks; bone meal 45% per use, like vanilla), if there is room. The leaves are a
			  real leaves block drawn with the 16x16 texture (binary alpha), decaying like vanilla when the trunk is a log;
			  the trunk is any block state or `content:<name>` of an existing block. `.withHeight(2-16, ..)`,
			  `.withCanopy(Canopy.BLOB|ROUND|CONE|FLAT, radius 1-4)` (oak, ball, spruce, acacia), `.withFruit(
			  DynamicFruitSpec.of("minecraft:apple", stageOverlays, minutesToRipen 2-240))`: 1-3 16x16 overlays drawn over the
			  leaves as the fruit ripens (ripe last; transparent pixels show the leaves), `.withBearing(0.02-1)` share of the
			  leaves that bear (default 0.25), `.withCount(min, max)` per pick. Players pick a ripe leaf by using it (it
			  flowers again); bone meal ripens it; breaking a ripe leaf drops the fruit, any leaf may drop the sapling (5%).
			  An apple sapling:

			  ```java
			  .withGrowth(DynamicGrowthSpec.of(List.of(sprout, sapling), 6)
			          .growsIntoTree(DynamicTreeSpec.of("minecraft:oak_log", DynamicTextureSpec.fromPng("textures/<id>/leaves.png"))
			                  .withHeight(4, 6).withCanopy(DynamicTreeSpec.Canopy.BLOB, 2)
			                  .withFruit(DynamicFruitSpec.of("minecraft:apple", List.of(blossom, green, red), 20))))
			  ```
			- Growth callback (any growing plant, crop, mushroom, or its tree's leaves): implement `PlantGrowthBehavior`
			  (`plantGrow(DynamicPlantGrowth growth)`) to run code before each step; return true when you did the step
			  yourself (the default is skipped). `growth.event()` is STAGE (a young plant advances), MATURE (a mature plant's
			  next step: its tree or structure; called on mature crops too, e.g. to spread mushrooms), FRUIT (a leaf ripens),
			  or HARVEST (a player picks ripe fruit); `cause()` is RANDOM_TICK, BONEMEAL, or PLAYER. Helpers: `growTree()`,
			  `growTree(pos)`, `growStructure(id)`, `setStage(n)`, `setFruit(n)`, `placePlant(pos, stage)`,
			  `placeLeaves(pos, fruit)`, `fruit()` (fresh fruit stacks), `remove()`, plus `level()`, `position()`,
			  `random()`, `player()`. E.g. a golden apple sapling that rarely bears a golden apple on HARVEST, or a mushroom
			  that spreads to a dark neighbour on MATURE.
			- Structures (up to 3; any block or entity result): `DynamicStructureTemplate.surface(id, palette, layers,
			  rarity)`, `.underground(id, palette, layers, rarity, minY, maxY)`, `.underwater(...)`. `palette` maps one
			  character to `minecraft:block[state]`, `minecraft:air` (carve), `self`, or `content:<name>` (another generated
			  block). `layers` go bottom to top; each layer lists rows north to south, each character a block west to east;
			  `.` and space keep the world's block. At most 15 x 16 x 15 and 1024 placed blocks (256 of them generated
			  blocks that are not natural forms), 24 keys. `rarity` is one
			  per N chunks (8-100000: a well 30-60, a shrine 150-400, a ruin 500+). `withLoot(DynamicStructureLoot.of(item,
			  min, max, chance)...)` fills every chest/barrel in it (`self` or `content:<name>` allowed). `withSlope(0-8)`
			  (ground height difference tolerated), `withSink(n)` (buried n blocks), `withFoundation("minecraft:cobblestone")`
			  (fills under it on slopes), `withHeight`, `withoutRotation()`, `withBiomes`. Directional states rotate with it.
			- Spawning (entities; up to 4): `DynamicMobSpawn.creature|monster|cave|water|air(weight, minGroup, maxGroup)`,
			  then `withLight(min, max)`, `withTime(DynamicSpawnTime.DAY|NIGHT|ANY)`, `withHeight`, `withMaxNearby(1-16)`,
			  `withBiomes`. Weight 1-100 against an empty draw of 60 (vanilla cow 8, zombie 95); groups up to 8. Natural
			  spawns appear 24-64 blocks from players and despawn when every player is far away; vehicles never spawn.
			- Biomes: `DynamicBiomeFilter.overworld()|nether()|end()|anywhere()`, then `withBiomes("minecraft:plains",
			  "#minecraft:is_forest")` and `without(...)`. Unknown ids and tags fail `verify`.

			`verify` checks every limit, reference, block state, and tag above, and that the world still has a free
			natural-form slot (48 ores, 48 plants). `preview` adds an ore cross-section with per-chunk counts, the growth
			stages, the grown tree with its leaves at each fruit stage, and an isometric render of each structure; Read them and fix proportions before finishing.
			""";

	private WorldgenContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.worldgen() + "\n");
	}
}
