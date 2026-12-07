package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/levelgen.md}: a realm whose every chunk comes from the result's own generator code. */
final class LevelgenContract {
	static final String PATH = "reference/contracts/levelgen.md";

	private static final String TEXT = """
			# Optional generated-level contract (a realm built by your code)

			A realm (`dimension.md`) can be a whole level your Java builds chunk by chunk: endless offices, mazes, flooded
			pool halls, catacombs, cities, sky bridges, anything. Use `DynamicRealmTerrain.generated("Name")` and write a
			class `Name implements LevelGenerator` in `GeneratedBehaviorImpl.java` (a `public static final class` nested in
			`GeneratedBehaviorImpl`, or another class of that file or a helper). Everything else about the realm (biomes,
			sky, fog, mobs, portal, gravity, weather) works as in `dimension.md`.

			```java
			builder.dimension(DynamicDimensionSpec.realm(DynamicRealmTerrain.generated("Office").withHeight(0, 32))
			        .withSky(DynamicRealmSky.enclosed(0.0F).withFixedTime(6000))
			        .withBiome(DynamicRealmBiome.of("office").withSky(0xd8c878, 0xb8a860).withFogDistance(48))
			        .withPlatform("minecraft:yellow_wool"));
			```

			```java
			import com.yeyito.littlechemistry.levelgen.*;

			public final class GeneratedBehaviorImpl implements DynamicBehavior {
			    public GeneratedBehaviorImpl() {}

			    public static final class Office implements LevelGenerator {
			        static final int FLOOR = 1, CEILING = 6;                // constants only: no other fields

			        @Override public void setup(LevelSetup setup) {          // once, before any chunk
			            setup.piece("lobby", LevelPiece.size(24, 7, 16)
			                    .fill(0, 0, 0, 23, 0, 15, "minecraft:smooth_quartz")
			                    .fill(0, 1, 0, 23, 5, 15, "minecraft:air")
			                    .container(3, 1, 3, "minecraft:chest[facing=south]", "minecraft:chests/simple_dungeon")
			                    .arrival(12, 1, 8, "lobby"));
			        }

			        @Override public void generate(LevelCanvas c) {          // one 16x16 chunk, absolute coordinates
			            LevelRooms plan = LevelRooms.of(c.seed(), 1).region(64).rooms(4, 14).doors(2).openness(0.1);
			            LevelBlock carpet = c.block("minecraft:yellow_wool"), wall = c.block("minecraft:smooth_sandstone");
			            LevelBlock tile = c.block("minecraft:white_concrete_powder"), lamp = c.block("content:office_lamp[state=on]");
			            for (int x = c.minX(); x <= c.maxX(); x++) for (int z = c.minZ(); z <= c.maxZ(); z++) {
			                c.set(x, FLOOR, z, carpet);
			                c.set(x, CEILING, z, Math.floorMod(x, 4) == 1 && Math.floorMod(z, 4) == 1 ? lamp : tile);
			                if (plan.wall(x, z)) c.column(x, z, FLOOR + 1, CEILING - 1, wall);
			                LevelGrid.Rect room = plan.room(x, z);
			                if (room != null && x == room.centerX() && z == room.centerZ()) c.arrival(x, FLOOR + 1, z, null);
			            }
			            // Big pieces: decide placements by a pure function of a coarse grid and stamp them from EVERY chunk
			            // they overlap (look one cell back so a piece starting in a neighbour cell is drawn here too).
			            for (int gx = LevelGrid.cell(c.minX(), 128) - 1; gx <= LevelGrid.cell(c.maxX(), 128); gx++)
			                for (int gz = LevelGrid.cell(c.minZ(), 128) - 1; gz <= LevelGrid.cell(c.maxZ(), 128); gz++)
			                    if (LevelNoise.chance(c.seed(), 7, gx, gz, 0.4))
			                        c.piece("lobby", gx * 128 + 40, FLOOR - 1, gz * 128 + 40, LevelNoise.range(c.seed(), 8, gx, gz, 0, 3), false);
			        }
			    }
			}
			```

			## Rules (verify enforces them)
			- Pure and deterministic: a chunk is a function of `c.seed()` and its position only. One generator instance
			  serves every chunk on many world-generation threads at once and chunks generate in any order, so the
			  generator class has NO fields, other classes it uses have no static state (static final primitives, Strings,
			  arrays of those, `List.of/Map.of`, records, and enums are fine; never modify them), and nothing touches the
			  world, entities, the server, threads, clocks, files, or reflection. Randomness comes from `LevelNoise` with
			  `c.seed()` (or `new java.util.Random(LevelNoise.hash(c.seed(), salt, x, z))`), never unseeded.
			- Cross-chunk layout = pure functions of ABSOLUTE coordinates: ask about neighbouring columns, rooms, or cells
			  freely (`plan.wall(x + 1, z)`). Expensive shared work (a region's plan) goes through
			  `LevelMemo.get(seed, salt, regionX, regionZ, (s, a, b) -> compute(s, a, b))` (bounded, thread-safe; the
			  value must not be modified; the lambda captures nothing).
			- Budget: about 25 ms per chunk on average (a typical plan is 1-5 ms), 400 ms at most. Every loop is metered:
			  a chunk past 2 s is stopped. Resolve blocks with `c.block(...)` once per chunk, outside per-block loops.
			- A chunk that throws or runs out of time gets a plain floor of the realm's platform block, and the failure is
			  sent to you for repair like any behavior failure (after 3 failures the realm stops calling the generator
			  until it is fixed). A repaired generator builds every chunk generated afterwards; chunks already generated
			  stay as they are.
			- Height: `withHeight(minY, height)` (multiples of 16; default y 0..63). Writes outside the chunk or height
			  are ignored, so draw shapes that cross chunk borders and each chunk keeps its own part.
			- Arrival: mark where travellers land with `c.arrival(x, y, z, tag)` (feet position: solid below, two free
			  blocks). Travel and exits use the nearest arrival point (null tag = default; a tag like "exit_b" names a
			  kind other exits can ask for). verify needs a standable default arrival within 128 blocks of 0, 0.

			## LevelCanvas (one chunk)
			- `seed()`, `chunkX()/chunkZ()`, `minX()..maxX()`, `minZ()..maxZ()` (this chunk), `minY()..maxY()` (the level),
			  `contains(x, z)`, `contains(x, y, z)`.
			- Blocks: `block(ref)` -> `LevelBlock`: `minecraft:<id>` with optional state (`minecraft:oak_stairs[facing=east,
			  half=top]`), `self`, `content:<name>`, and a generated block's variant `content:<name>[state=<variant>]`
			  (`facing=north|east|south|west` for directional ones); `air()`.
			  `set(x, y, z, block)`, `fill(x0, y0, z0, x1, y1, z1, block)`, `column(x, z, y0, y1, block)`, `layer(y, block)`,
			  `get(x, y, z)` / `solid(x, y, z)` / `top(x, z)` (what this chunk holds so far).
			- Light comes from the blocks: any light-emitting block (sea lantern, glowstone, a generated block's lit state)
			  lights the level; an enclosed realm with ambient light 0 is dark except where you place lights.
			- Containers: `container(x, y, z, block, "minecraft:chests/simple_dungeon")` (vanilla loot table) or
			  `container(x, y, z, block, LevelLoot.of().add("minecraft:bread", 1, 4, 0.6).add("content:keycard", 1))`;
			  the block must hold items (chest, barrel, a generated storage block...).
			- Markers: `arrival(x, y, z, tag)`, `spawn(x, y, z, "minecraft:zombie" | "content:<entity>" | "self")` (placed
			  once when the chunk generates), `marker(x, y, z, kind, value)` (any named point; behaviors find them with
			  `LevelMarkers.near(level, pos, kind, radius)` / `LevelMarkers.arrival(level, pos, tag)`).
			- Pieces: `piece(id, x, y, z, rotation 0-3 clockwise, mirror)` stamps a registered piece with its lowest corner
			  at (x, y, z) (rotations 1/3 swap its x/z size, `pieceSize(id, rotation)`); unset cells keep what is there.
			- `random(salt, x, z)`, `random(salt, x, y, z)`, `memo(salt, a, b, compute)`.

			## Setup and pieces
			`setup(LevelSetup s)`: `s.seed()`, `s.minY()/maxY()`, `s.piece(id, LevelPiece...)`, `s.structure(id,
			"minecraft:village/plains/houses/plains_small_house_1")` (any vanilla structure template, chests keep their loot
			tables). `LevelPiece.size(x, y, z)` (up to 1024 per side, 4M cells): `key(char, ref)` + `layer(y, rows...)` (rows
			along z, one char per x, ' ' leaves a cell unset), `set`, `fill`, `container`, `arrival`, `spawn`, `marker`.

			## Layout helpers (pure, cached)
			- `LevelNoise`: `hash/random/chance/range/pick/weighted(seed, salt, x, z)`, smooth `value(seed, salt, x, z, cell)`
			  (0..1, also 3D), `perlin` and `fbm` (-1..1), `cellular` (Worley: distances, nearest point, region cell) and
			  `regionId` (Voronoi districts).
			- `LevelGrid`: `cell/local` (regular grid), `span(seed, salt, c, min, max)` (an irregular lattice of strips
			  min..max long: rooms of varying size along one axis), `Rect`.
			- `LevelRooms`: endless connected floor plan of rooms and doorways (regions, room sizes, door width, openness,
			  doors per region side): `wall/door/at(x, z)`, `room(x, z)` (a `Rect`), `roomId`, `plan(rx, rz)`.
			- `LevelMaze`: endless maze of halls `cell - 1` wide (`cell`, `region`, `loops`): `wall(x, z)`, `open(cx, cz, dir)`,
			  `exits(cx, cz)` (1 = dead end).
			- Biomes: override `int biome(long seed, int x, int y, int z)` to choose one of the realm's biomes (0-based
			  `withBiome` order) per 4-block cell (-1 = the realm's own patches): wet rooms, dark wings, different fog.

			## Check your level
			`preview` adds `level-map.png` (a 256x256-block plan cut just above the walking floor around the default
			arrival: walls, floors, lit spots, arrivals green, spawns red, containers gold, markers cyan; and the view
			from above), `level-slice.png` (vertical slices), and `level-detail.png` (8 px per block around the arrival),
			with chunk timing. `verify` loads your generator from the compiled source, generates 55 chunks near and far
			twice (a second instance, several threads, reverse order) and compares them, times them against the budget,
			and checks the arrival point.
			""";

	private LevelgenContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT + "\n" + ApiDigest.levelgen() + "\n");
	}
}
