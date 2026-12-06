package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockDrops;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicMaterial;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicWorldgenSpecTest {
	static final DynamicTextureSpec ORE = texture("7D7D7DFF", "40C0E0FF");
	private static final DynamicTextureSpec SPROUT = texture("00000000", "30A030FF");

	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	static DynamicTextureSpec texture(String main, String edge) {
		return new DynamicTextureSpec(List.of(main, edge), Stream.concat(
				Stream.generate(() -> "0".repeat(16)).limit(12), Stream.generate(() -> "1".repeat(16)).limit(4)).toList());
	}

	static DynamicBlockModel model(DynamicTextureSpec texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("main", null));
		return new DynamicBlockModel(List.of(new DynamicBlockTexture("main", "a".repeat(64), texture)), "main", faces, List.of());
	}

	static DynamicContentDefinition block(String name, DynamicBlockShape shape, DynamicTextureSpec texture,
			DynamicWorldgenSpec worldgen) {
		DynamicBlockProperties properties = new DynamicBlockProperties(DynamicMaterial.STONE, 3F, DynamicTool.PICKAXE,
				true, shape, false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT);
		return new DynamicContentDefinition(DynamicContentType.BLOCK, name, name, "", DynamicRarity.COMMON, 0L, "a".repeat(64),
				texture, null, null, properties, null, null, DynamicBehaviorSource.completeLegacySource(null), model(texture),
				List.of(), null, null, null, DynamicItemVisuals.NONE, null, null, null, com.yeyito.littlechemistry.content.DynamicItemComponents.NONE, null, List.of(), null, null, null, worldgen);
	}

	static DynamicStructureTemplate shrine() {
		Map<String, String> palette = new LinkedHashMap<>();
		palette.put("c", "minecraft:cobblestone");
		palette.put("s", "self");
		palette.put("b", "minecraft:barrel[facing=up]");
		return DynamicStructureTemplate.surface("shrine", palette, List.of(
				List.of("ccc", "cbc", "ccc"),
				List.of("c.c", "...", "c.c"),
				List.of("...", ".s.", "...")), 120)
				.withLoot(DynamicStructureLoot.of("minecraft:emerald", 1, 3, 0.5F), DynamicStructureLoot.of("self", 2, 4, 1F))
				.withFoundation("minecraft:cobblestone").withBiomes(DynamicBiomeFilter.overworld().withBiomes("#minecraft:is_forest"));
	}

	static DynamicWorldgenSpec oreSpec() {
		return DynamicWorldgenSpec.natural()
				.withOre(DynamicOreVein.stone(-48, 24, 6, 2.5F).withTriangle().withAirExposure(0.5F))
				.withPatch(DynamicPlantPatch.caveFloor(-40, 30, 0.2F, 4, 3))
				.withStructure(shrine())
				.withDeepslateTexture(ORE)
				.withExperience(1, 4)
				.withSlot(3);
	}

	@Test
	void catalogRoundTripKeepsEveryRule() {
		DynamicContentDefinition ore = block("glimmer_ore", DynamicBlockShape.FULL_CUBE, ORE, oreSpec());
		DynamicWorldgenSpec plantSpec = DynamicWorldgenSpec.natural()
				.withPatch(DynamicPlantPatch.surface(0.3F, 8, 3).withRandomStage())
				.withGrowth(DynamicGrowthSpec.of(List.of(SPROUT, SPROUT), 4F).withLight(7).withSoil("minecraft:farmland"))
				.withSlot(0);
		DynamicContentDefinition plant = block("sunroot", DynamicBlockShape.CROSS, SPROUT, plantSpec);
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(ore, plant));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(31, DynamicContentJson.CURRENT_FORMAT);
		assertEquals(ore.worldgen(), decoded.definitions().get(0).worldgen());
		assertEquals(plantSpec, decoded.definitions().get(1).worldgen());
	}

	@Test
	void spawnRulesRoundTripThroughJson() {
		DynamicWorldgenSpec spec = DynamicWorldgenSpec.natural()
				.withSpawn(DynamicMobSpawn.cave(30, 1, 3).withTime(DynamicSpawnTime.NIGHT).withMaxNearby(5)
						.withBiomes(DynamicBiomeFilter.overworld().without("minecraft:deep_dark")))
				.withSpawn(DynamicMobSpawn.water(5, 2, 4));
		assertEquals(spec, DynamicWorldgenJson.decode(DynamicWorldgenJson.encode(spec)));
	}

	@Test
	void limitsAreReportedTogether() {
		var outcome = ValidationProblems.collect(() -> DynamicWorldgenSpec.natural()
				.withOre(DynamicOreVein.stone(10, 5, 40, 30F))
				.withStructure(DynamicStructureTemplate.surface("bad", Map.of("x", "minecraft:stone"),
						List.of(List.of("xx", "x"), List.of("yy", "yy")), 2)));
		Set<String> problems = new HashSet<>(outcome.problems());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("minY..maxY")), problems::toString);
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("vein size")), problems::toString);
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("veinsPerChunk")), problems::toString);
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("rarity")), problems::toString);
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("characters")), problems::toString);
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("missing from the palette")), problems::toString);
	}

	@Test
	void kindAndShapeRulesHold() {
		DynamicWorldgenSpec ores = DynamicWorldgenSpec.natural().withOre(DynamicOreVein.stone(0, 40, 4, 1F));
		assertThrows(IllegalArgumentException.class, () -> block("flower", DynamicBlockShape.CROSS, SPROUT, ores));
		DynamicWorldgenSpec growth = DynamicWorldgenSpec.natural().withGrowth(DynamicGrowthSpec.of(List.of(SPROUT), 5F));
		assertThrows(IllegalArgumentException.class, () -> block("rock", DynamicBlockShape.FULL_CUBE, ORE, growth.withSlot(1)));
		DynamicWorldgenSpec spawns = DynamicWorldgenSpec.natural().withSpawn(DynamicMobSpawn.creature(10, 1, 2));
		assertThrows(IllegalArgumentException.class, () -> block("rock", DynamicBlockShape.FULL_CUBE, ORE, spawns));
		// A natural form needs a slot, and a definition without one may not claim one.
		assertThrows(IllegalArgumentException.class, () -> block("rock", DynamicBlockShape.FULL_CUBE, ORE, ores));
		assertThrows(IllegalArgumentException.class, () -> block("rock", DynamicBlockShape.SLAB, ORE,
				DynamicWorldgenSpec.natural().withStructure(shrine()).withSlot(2)));
		// Other shapes are block entities: a lower cap at load; verify applies the model-aware budget (PlacedBlockCost).
		assertThrows(IllegalArgumentException.class, () -> block("lamp", DynamicBlockShape.SLAB, ORE,
				DynamicWorldgenSpec.natural().withPatch(DynamicPlantPatch.surface(1F, 32, 3))));
		block("lamp", DynamicBlockShape.SLAB, ORE, DynamicWorldgenSpec.natural().withPatch(DynamicPlantPatch.surface(1F, 8, 3)));
		assertEquals(NaturalPool.CUBE, NaturalSlots.pool(block("ok", DynamicBlockShape.FULL_CUBE, ORE, ores.withSlot(7))));
	}

	@Test
	void emptySpecsAreDropped() {
		assertNull(block("plain", DynamicBlockShape.FULL_CUBE, ORE, DynamicWorldgenSpec.natural()).worldgen());
	}

	@Test
	void slotsPreferNeverUsedThenOldestReleased(@TempDir Path directory) throws Exception {
		List<DynamicContentDefinition> catalog = new ArrayList<>();
		DynamicWorldgenSpec ores = DynamicWorldgenSpec.natural().withOre(DynamicOreVein.stone(0, 40, 4, 1F));
		catalog.add(block("a", DynamicBlockShape.FULL_CUBE, ORE, ores.withSlot(0)));
		catalog.add(block("b", DynamicBlockShape.FULL_CUBE, ORE, ores.withSlot(2)));
		Path released = directory.resolve("natural-slots.txt");
		assertEquals(1, NaturalSlots.assign(ores, DynamicContentType.BLOCK, catalog.getFirst().block(), false, catalog, released).slot());
		NaturalSlots.release(released, catalog, Set.of("b"));
		catalog.remove(1);
		// Slot 2 was released: never-used slot 1 still comes first, and 2 is only reused once the pool runs out.
		assertEquals(1, NaturalSlots.assign(ores, DynamicContentType.BLOCK, catalog.getFirst().block(), false, catalog, released).slot());
		for (int slot = 1; slot < DynamicWorldgenSpec.SLOTS; slot++) {
			if (slot != 2) catalog.add(block("x" + slot, DynamicBlockShape.FULL_CUBE, ORE, ores.withSlot(slot)));
		}
		assertEquals(2, NaturalSlots.assign(ores, DynamicContentType.BLOCK, catalog.getFirst().block(), false, catalog, released).slot());
		catalog.add(block("last", DynamicBlockShape.FULL_CUBE, ORE, ores.withSlot(2)));
		assertEquals(0, NaturalSlots.free(NaturalPool.CUBE, catalog));
		assertThrows(IllegalArgumentException.class,
				() -> NaturalSlots.assign(ores, DynamicContentType.BLOCK, catalog.getFirst().block(), false, catalog, released));
		catalog.add(block("twin", DynamicBlockShape.FULL_CUBE, ORE, ores.withSlot(5)));
		assertThrows(IllegalArgumentException.class, () -> NaturalSlots.validateCatalog(catalog));
	}

	@Test
	void rotationKeepsTheFootprintInPlace() {
		BlockPos origin = new BlockPos(100, 64, 200);
		int sizeX = 3;
		int sizeZ = 2;
		for (Rotation rotation : Rotation.values()) {
			Set<BlockPos> cells = new HashSet<>();
			BlockPos.MutableBlockPos out = new BlockPos.MutableBlockPos();
			for (int x = 0; x < sizeX; x++) for (int z = 0; z < sizeZ; z++) {
				WorldgenPlacer.rotated(origin, x, 0, z, sizeX, sizeZ, rotation, out);
				cells.add(out.immutable());
			}
			assertEquals(sizeX * sizeZ, cells.size(), rotation::toString);
			boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
			int spanX = quarter ? sizeZ : sizeX;
			int spanZ = quarter ? sizeX : sizeZ;
			for (BlockPos cell : cells) {
				assertTrue(cell.getX() >= origin.getX() && cell.getX() < origin.getX() + spanX, rotation + " " + cell);
				assertTrue(cell.getZ() >= origin.getZ() && cell.getZ() < origin.getZ() + spanZ, rotation + " " + cell);
			}
		}
		BlockPos.MutableBlockPos out = new BlockPos.MutableBlockPos();
		WorldgenPlacer.rotated(origin, 0, 0, 0, sizeX, sizeZ, Rotation.CLOCKWISE_90, out);
		// Clockwise seen from above: the north-west corner moves to the north-east.
		assertEquals(origin.offset(sizeZ - 1, 0, 0), out.immutable());
	}

	@Test
	void fractionalCountsAverageOut() {
		RandomSource random = RandomSource.create(42);
		long total = 0;
		for (int index = 0; index < 20_000; index++) total += WorldgenPlacer.count(2.25F, random);
		assertEquals(2.25, total / 20_000.0, 0.03);
	}

	@Test
	void veinsAreConnectedAndBounded() {
		RandomSource random = RandomSource.create(7);
		for (int trial = 0; trial < 200; trial++) {
			BlockPos center = new BlockPos(0, 0, 0);
			Set<BlockPos> placed = new HashSet<>();
			int size = 1 + trial % 32;
			int count = WorldgenPlacer.vein(center, size, random, position -> placed.add(position.immutable()));
			assertEquals(placed.size(), count);
			assertTrue(count <= size);
			assertTrue(count >= Math.min(size, 1));
			for (BlockPos position : placed) {
				assertTrue(Math.abs(position.getX()) <= 7 && Math.abs(position.getY()) <= 7 && Math.abs(position.getZ()) <= 7);
				boolean linked = position.equals(center);
				for (Direction direction : Direction.values()) linked |= placed.contains(position.relative(direction));
				assertTrue(linked, position::toString);
			}
		}
		// Triangle heights stay in range and cluster in the middle.
		DynamicOreVein triangle = DynamicOreVein.stone(-60, 20, 4, 1F).withTriangle();
		int middle = 0;
		for (int index = 0; index < 4000; index++) {
			int y = WorldgenPlacer.veinY(triangle, random);
			assertTrue(y >= -60 && y <= 20);
			if (y >= -40 && y <= 0) middle++;
		}
		assertTrue(middle > 2600, "triangle middle half holds " + middle);
	}

	@Test
	void growthRateMatchesMinutesPerStage() {
		DynamicGrowthSpec growth = DynamicGrowthSpec.of(List.of(SPROUT), 5F);
		double secondsPerStage = DynamicGrowthSpec.SECONDS_PER_RANDOM_TICK / growth.chancePerRandomTick();
		assertEquals(300, secondsPerStage, 0.01);
		// The fastest allowed growth stays below one stage per random tick.
		assertTrue(DynamicGrowthSpec.of(List.of(SPROUT), 1.2F).chancePerRandomTick() < 1.0);
	}

	@Test
	void naturalArtIsOpaqueForCubesAndCutOutForPlants() {
		DynamicWorldgenSpec spec = oreSpec();
		int[][] cube = NaturalArt.cube(model(texture("7D7D7D80", "40C0E0FF")), spec);
		for (int[] face : cube) for (int pixel : face) assertEquals(0xFF, pixel >>> 24);
		int[][] plant = NaturalArt.plant(model(texture("30A03070", "00000000")),
				DynamicWorldgenSpec.natural().withGrowth(DynamicGrowthSpec.of(List.of(SPROUT), 5F)));
		assertEquals(NaturalPlantBlock.STAGES, plant.length);
		for (int[] stage : plant) for (int pixel : stage) assertTrue(pixel >>> 24 == 0 || pixel >>> 24 == 0xFF);
	}

	@Test
	void structureShapeAndCounts() {
		DynamicStructureTemplate shrine = shrine();
		assertEquals(3, shrine.sizeX());
		assertEquals(3, shrine.sizeY());
		assertEquals(3, shrine.sizeZ());
		assertEquals(12, shrine.count('c'));
		assertEquals('s', shrine.key(1, 2, 1));
		assertEquals(0, shrine.key(1, 1, 1));
		assertEquals(DynamicStructurePlacement.BURIED, shrine.withSink(2).placement());
	}
}
