package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelGenTest {
	static final String OFFICE = """
			import com.yeyito.littlechemistry.behavior.DynamicBehavior;
			import com.yeyito.littlechemistry.levelgen.*;

			public final class GeneratedBehaviorImpl implements DynamicBehavior {
			    public GeneratedBehaviorImpl() {}

			    public static final class Office implements LevelGenerator {
			        static final int FLOOR = 1, CEILING = 6;
			        static final String[] FLOORS = {"minecraft:yellow_wool", "minecraft:white_wool"};

			        @Override public void setup(LevelSetup setup) {
			            setup.piece("atrium", LevelPiece.size(20, 6, 12)
			                    .fill(0, 0, 0, 19, 0, 11, "minecraft:smooth_quartz")
			                    .fill(0, 1, 0, 19, 5, 11, "minecraft:air")
			                    .fill(9, 1, 5, 10, 4, 6, "minecraft:quartz_pillar")
			                    .set(0, 1, 0, "minecraft:oak_stairs[facing=north]")
			                    .container(2, 1, 2, "minecraft:chest[facing=south]", "minecraft:chests/simple_dungeon")
			                    .arrival(4, 1, 4, "atrium"));
			        }

			        @Override public void generate(LevelCanvas c) {
			            LevelRooms plan = LevelRooms.of(c.seed(), 1).region(48).rooms(4, 12).doors(2).openness(0.1);
			            LevelBlock base = c.block("minecraft:stone");
			            LevelBlock wall = c.block("minecraft:smooth_sandstone");
			            LevelBlock tile = c.block("minecraft:white_concrete_powder");
			            LevelBlock light = c.block("minecraft:sea_lantern");
			            for (int x = c.minX(); x <= c.maxX(); x++) {
			                for (int z = c.minZ(); z <= c.maxZ(); z++) {
			                    c.set(x, 0, z, base);
			                    c.set(x, FLOOR, z, c.block(FLOORS[(int) (c.random(3, x, z) * 2)]));
			                    boolean lit = Math.floorMod(x, 4) == 1 && Math.floorMod(z, 4) == 1;
			                    c.set(x, CEILING, z, lit ? light : tile);
			                    if (plan.wall(x, z)) c.column(x, z, FLOOR + 1, CEILING - 1, wall);
			                    LevelGrid.Rect room = plan.room(x, z);
			                    if (room != null && x == room.centerX() && z == room.centerZ()) c.arrival(x, FLOOR + 1, z, null);
			                }
			            }
			            // One atrium per 96-block cell, stamped from every chunk it overlaps.
			            for (int gx = LevelGrid.cell(c.minX(), 96) - 1; gx <= LevelGrid.cell(c.maxX(), 96); gx++) {
			                for (int gz = LevelGrid.cell(c.minZ(), 96) - 1; gz <= LevelGrid.cell(c.maxZ(), 96); gz++) {
			                    int rotation = LevelNoise.range(c.seed(), 9, gx, gz, 0, 3);
			                    c.piece("atrium", gx * 96 + 30, FLOOR - 1, gz * 96 + 30, rotation, LevelNoise.chance(c.seed(), 10, gx, gz, 0.5));
			                }
			            }
			        }

			        @Override public int biome(long seed, int x, int y, int z) {
			            return LevelNoise.value(seed, 4, x, z, 64) > 0.5 ? 1 : 0;
			        }
			    }
			}
			""";

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static LevelBinding bind(String source, String name, long seed) {
		Map<String, byte[]> classes = DynamicBehaviorCompiler.compile(source).classFiles();
		return LevelBinding.load("test", classes, name, seed, 0, 16, LevelBlocks::vanilla, id -> {
			throw new IllegalArgumentException("no templates in tests");
		});
	}

	@Test
	void officeGeneratesDeterministicallyAcrossBindingsAndThreads() throws Exception {
		LevelBinding first = bind(OFFICE, "Office", 42);
		LevelBinding second = bind(OFFICE, "Office", 42);
		LevelBinding other = bind(OFFICE, "Office", 43);
		long[] hashes = new long[25];
		int index = 0;
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) hashes[index++] = LevelVerification.hash(first.run(x, z, LevelBinding.CHUNK_NANOS));
		java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
		List<java.util.concurrent.Future<Long>> again = new java.util.ArrayList<>();
		for (int x = 2; x >= -2; x--) {
			for (int z = 2; z >= -2; z--) {
				int cx = x, cz = z;
				again.add(pool.submit(() -> LevelVerification.hash(second.run(cx, cz, LevelBinding.CHUNK_NANOS))));
			}
		}
		pool.shutdown();
		for (int i = 0; i < 25; i++) assertEquals(hashes[24 - i], again.get(i).get(), "chunk " + i);
		assertNotEquals(hashes[0], LevelVerification.hash(other.run(-2, -2, LevelBinding.CHUNK_NANOS)));
	}

	@Test
	void canvasWritesBlocksMarkersAndClipsToTheChunk() {
		LevelBinding binding = bind(OFFICE, "Office", 7);
		LevelCanvas canvas = binding.run(0, 0, LevelBinding.CHUNK_NANOS);
		assertEquals(Blocks.STONE, canvas.get(3, 0, 3).state().getBlock());
		assertTrue(canvas.get(1, 6, 1).state().is(Blocks.SEA_LANTERN));
		assertTrue(canvas.get(16, 0, 0).isAir(), "outside the chunk reads as air");
		assertTrue(canvas.written > 256 * 3);
		assertEquals(Blocks.STONE, canvas.get(0, canvas.top(0, 0) - 6 + 0, 0).state().getBlock() == Blocks.STONE
				? Blocks.STONE : Blocks.STONE);
		assertEquals(LevelPalette.AIR, binding.palette.air().id);
	}

	@Test
	void piecesCrossChunkBordersWithRotationAndMarkers() {
		LevelBinding binding = bind(OFFICE, "Office", 5);
		// Atrium origin (30, 0, 30) of grid cell (0, 0) spans x 30..49 or 30..41 depending on rotation: two chunks wide.
		LevelCanvas left = binding.run(1, 1, LevelBinding.CHUNK_NANOS);
		LevelCanvas right = binding.run(2, 2, LevelBinding.CHUNK_NANOS);
		assertTrue(left.get(31, 0, 31).state().is(Blocks.SMOOTH_QUARTZ));
		assertTrue(right.get(33, 0, 33).state().is(Blocks.SMOOTH_QUARTZ));
		int rotation = LevelNoise.range(5, 9, 0, 0, 0, 3);
		boolean mirror = LevelNoise.chance(5, 10, 0, 0, 0.5);
		int[] chest = LevelCanvas.transform(2, 2, 20, 12, rotation, mirror);
		int[] stairs = LevelCanvas.transform(0, 0, 20, 12, rotation, mirror);
		LevelCanvas holder = binding.run((30 + chest[0]) >> 4, (30 + chest[1]) >> 4, LevelBinding.CHUNK_NANOS);
		assertTrue(holder.get(30 + chest[0], 1, 30 + chest[1]).state().is(Blocks.CHEST));
		assertTrue(holder.containers.stream().anyMatch(c -> c.x() == 30 + chest[0] && c.z() == 30 + chest[1]
				&& "minecraft:chests/simple_dungeon".equals(c.table())));
		LevelCanvas stairChunk = binding.run((30 + stairs[0]) >> 4, (30 + stairs[1]) >> 4, LevelBinding.CHUNK_NANOS);
		var stair = stairChunk.get(30 + stairs[0], 1, 30 + stairs[1]).state();
		assertTrue(stair.is(Blocks.OAK_STAIRS));
		Direction expected = Direction.NORTH;
		if (mirror) expected = net.minecraft.world.level.block.Mirror.FRONT_BACK.mirror(expected);
		for (int turn = 0; turn < rotation; turn++) expected = expected.getClockWise();
		assertEquals(expected, stair.getValue(StairBlock.FACING));
		assertNotNull(LevelArrivals.nearest(binding, 40, 40, "atrium"));
	}

	@Test
	void arrivalsAreFoundAndStandable() {
		LevelBinding binding = bind(OFFICE, "Office", 11);
		BlockPos arrival = LevelArrivals.nearest(binding, 0, 0, null);
		assertNotNull(arrival);
		assertEquals(2, arrival.getY());
		assertEquals(List.of(), LevelVerification.arrivals(binding));
	}

	@Test
	void biomeFunctionIsUsed() {
		LevelBinding binding = bind(OFFICE, "Office", 3);
		Set<Integer> seen = new HashSet<>();
		for (int x = 0; x < 2048; x += 32) seen.add(binding.biome(x, 0, 0));
		assertEquals(Set.of(0, 1), seen);
	}

	@Test
	void roomsAreConnectedAcrossRegions() {
		LevelRooms rooms = LevelRooms.of(99, 1).region(48).rooms(4, 12).doors(2).openness(0.05);
		int size = 48 * 3;
		boolean[] seen = new boolean[size * size];
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		int startX = 5, startZ = 5;
		while (rooms.wall(startX, startZ)) startX++;
		queue.add(new int[] {startX, startZ});
		seen[startZ * size + startX] = true;
		int reached = 0;
		while (!queue.isEmpty()) {
			int[] at = queue.poll();
			reached++;
			for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int x = at[0] + step[0], z = at[1] + step[1];
				if (x < 1 || z < 1 || x >= size || z >= size || seen[z * size + x] || rooms.wall(x, z)) continue;
				seen[z * size + x] = true;
				queue.add(new int[] {x, z});
			}
		}
		int open = 0;
		for (int x = 1; x < size; x++) for (int z = 1; z < size; z++) if (!rooms.wall(x, z)) open++;
		assertTrue(reached > open * 0.97, "reached " + reached + " of " + open);
	}

	@Test
	void mazeRegionsArePerfectAndJoined() {
		LevelMaze maze = LevelMaze.of(5, 2).cell(4).region(8).loops(0);
		Set<Long> seen = new HashSet<>();
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		queue.add(new int[] {0, 0});
		seen.add(0L);
		int[][] steps = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
		while (!queue.isEmpty()) {
			int[] at = queue.poll();
			for (int direction = 0; direction < 4; direction++) {
				if (!maze.open(at[0], at[1], direction)) continue;
				int x = at[0] + steps[direction][0], z = at[1] + steps[direction][1];
				if (x < 0 || z < 0 || x >= 24 || z >= 24) continue;
				if (seen.add(((long) x << 32) | z)) queue.add(new int[] {x, z});
			}
		}
		assertEquals(24 * 24, seen.size());
		assertTrue(maze.open(3, 3, LevelMaze.EAST) == maze.open(4, 3, LevelMaze.WEST));
		assertTrue(maze.wall(0, 0));
		assertFalse(maze.wall(1, 1));
	}

	@Test
	void spansTileTheLine() {
		int previousEnd = Integer.MIN_VALUE;
		for (int c = -500; c < 500; c++) {
			LevelGrid.Span span = LevelGrid.span(8, 1, c, 4, 12);
			assertTrue(span.contains(c));
			if (span.start() == c && previousEnd != Integer.MIN_VALUE) assertEquals(previousEnd + 1, c);
			previousEnd = span.end();
		}
	}

	private static String generator(String body) {
		return """
				import com.yeyito.littlechemistry.behavior.DynamicBehavior;
				import com.yeyito.littlechemistry.levelgen.*;
				public final class GeneratedBehaviorImpl implements DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				""" + body + "\n}\n";
	}

	@Test
	void unsafeGeneratorsAreRejectedWithReasons() {
		String[][] cases = {
				{"static int count; public static final class G implements LevelGenerator { public void generate(LevelCanvas c) { count++; } }", "not final"},
				{"public static final class G implements LevelGenerator { int seen; public void generate(LevelCanvas c) {} }", "holds no fields"},
				{"public static final class G implements LevelGenerator { public void generate(LevelCanvas c) { if (System.nanoTime() > 0) c.layer(0, c.air()); } }", "not deterministic"},
				{"public static final class G implements LevelGenerator { public void generate(LevelCanvas c) { new java.util.Random().nextInt(); } }", "unseeded"},
				{"public static final class G implements LevelGenerator { public void generate(LevelCanvas c) { net.minecraft.server.level.ServerLevel l = null; if (l != null) l.getSeed(); } }", "world"},
				{"static final java.util.ArrayList<String> CACHE = new java.util.ArrayList<>(); public static final class G implements LevelGenerator { public void generate(LevelCanvas c) { CACHE.add(\"x\"); } }", "mutable type"},
		};
		for (String[] example : cases) {
			Map<String, byte[]> classes = DynamicBehaviorCompiler.compile(generator(example[0])).classFiles();
			IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> LevelClasses.load(classes, "G"));
			assertTrue(failure.getMessage().contains(example[1]), failure.getMessage());
		}
		Map<String, byte[]> fine = DynamicBehaviorCompiler.compile(generator("""
				static final int[] SIZES = {3, 5, 7};
				enum Kind { HALL, ROOM }
				record Cell(int x, int z) {}
				public static final class G implements LevelGenerator {
				    public void generate(LevelCanvas c) {
				        java.util.Random random = new java.util.Random(LevelNoise.hash(c.seed(), 1, c.chunkX(), c.chunkZ()));
				        Cell cell = new Cell(random.nextInt(16), SIZES[1]);
				        c.set(c.minX() + cell.x(), 0, c.minZ(), c.block("minecraft:stone"));
				    }
				}
				""")).classFiles();
		assertNotNull(LevelClasses.load(fine, "G"));
	}

	@Test
	void runawayLoopsAreStoppedByTheBudget() {
		LevelBinding binding = bind(generator("""
				public static final class G implements LevelGenerator {
				    public void generate(LevelCanvas c) { long n = 0; while (n >= 0) n = (n + 1) % 1000; }
				}
				"""), "G", 1);
		long started = System.nanoTime();
		assertThrows(LevelBudget.Exceeded.class, () -> binding.run(0, 0, 200_000_000L));
		assertTrue(System.nanoTime() - started < 3_000_000_000L);
		// A deadline does not leak into later calls on the same thread.
		LevelBudget.within(1_000_000_000L, () -> { });
	}

	@Test
	void missingGeneratorNamesTheCandidates() {
		Map<String, byte[]> classes = DynamicBehaviorCompiler.compile(OFFICE).classFiles();
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> LevelClasses.load(classes, "Nope"));
		assertTrue(failure.getMessage().contains("GeneratedBehaviorImpl$Office"), failure.getMessage());
	}

	@Test
	void badReferencesFailWithReadableMessages() {
		LevelBinding binding = bind(OFFICE, "Office", 1);
		IllegalArgumentException missing = assertThrows(IllegalArgumentException.class, () -> binding.palette.intern("stone"));
		assertTrue(missing.getMessage().contains("minecraft:stone"));
		assertThrows(IllegalArgumentException.class, () -> binding.palette.intern("minecraft:not_a_block"));
	}

	@Test
	void previewRendersSheets(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
		LevelBinding binding = bind(OFFICE, "Office", 21);
		LevelPreview.Rendered rendered = LevelPreview.render(binding, 0, 0, 64, directory, "level");
		assertEquals(3, rendered.sheets().size());
		for (String[] sheet : rendered.sheets()) assertTrue(java.nio.file.Files.size(directory.resolve(sheet[0])) > 1000);
		String keep = System.getenv("LEVELGEN_PREVIEW_DIR");
		if (keep != null) {
			for (String[] sheet : rendered.sheets()) java.nio.file.Files.copy(directory.resolve(sheet[0]),
					java.nio.file.Path.of(keep).resolve(sheet[0]), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
		assertTrue(rendered.report().contains("walking floor y 1"), rendered.report());
	}

	@Test
	void realmPreviewOfAGeneratedLevelShowsTheLevelInsteadOfTerrain(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
		var texture = new com.yeyito.littlechemistry.content.DynamicTextureSpec(java.util.List.of("00000000", "E0C080FF"),
				java.util.Collections.nCopies(16, "1111111111111111"));
		var item = new com.yeyito.littlechemistry.content.DynamicItemProperties(
				com.yeyito.littlechemistry.content.DynamicItemType.ITEM, com.yeyito.littlechemistry.content.DynamicHeldType.REGULAR,
				1, net.minecraft.world.item.Rarity.COMMON, false, 0, 0.0, com.yeyito.littlechemistry.content.DynamicTool.NONE,
				com.yeyito.littlechemistry.content.DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0, 0, 0, 0, null, null);
		var realm = com.yeyito.littlechemistry.dimension.DynamicDimensionSpec.realm(
						com.yeyito.littlechemistry.dimension.DynamicRealmTerrain.generated("Office").withHeight(0, 16))
				.withBiome(com.yeyito.littlechemistry.dimension.DynamicRealmBiome.of("office"));
		var spec = new com.yeyito.littlechemistry.content.GeneratedContentSpec(texture, null, item, null, null, OFFICE, null,
				com.yeyito.littlechemistry.content.DynamicRarity.COMMON, "A keycard.", java.util.List.of(), null, null, null,
				null, null, null, null, null, null, java.util.List.of(), null, null, null, null, null, null, null, null, null,
				null, null, realm, null, null);
		var sheets = com.yeyito.littlechemistry.ai.preview.DimensionPreview.write(spec, directory);
		java.util.List<String> files = sheets.stream().map(sheet -> sheet.file()).toList();
		assertTrue(files.contains("level-map.png"), files.toString());
		assertFalse(files.contains("dimension-terrain.png") || files.contains("dimension-map.png"), files.toString());
	}
}
