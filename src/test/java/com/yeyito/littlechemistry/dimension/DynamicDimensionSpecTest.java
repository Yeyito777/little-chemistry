package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.worldgen.DynamicOreVein;
import com.yeyito.littlechemistry.worldgen.DynamicPlantPatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicDimensionSpecTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	static DynamicDimensionSpec crystalCavern() {
		return DynamicDimensionSpec.realm(DynamicRealmTerrain.caves().withStone("minecraft:calcite")
						.withDeep("minecraft:amethyst_block").withFluid("minecraft:water").withSeaLevel(-20))
				.withSky(DynamicRealmSky.enclosed(0.25F).withFixedTime(18000))
				.withBiome(DynamicRealmBiome.of("geode_halls").withWeight(3)
						.withSurface("minecraft:amethyst_block", "minecraft:calcite")
						.withSky(0x2a1240, 0x6b3fa0).withWater(0x9f6bff, 0x2a0b4d).withFogDistance(48)
						.withParticles("minecraft:end_rod", 0.004F)
						.withSounds("minecraft:ambient.crimson_forest.loop", null),
						DynamicRealmBiome.of("glow_pools").withPlants(0x50ffd0, -1))
				.withGravity(0.8F)
				.withMob(DynamicRealmMob.of("minecraft:allay", 10, 1, 2), DynamicRealmMob.of("content:shard_wisp", 20, 1, 3))
				.withFeature(DynamicRealmFeature.patch("minecraft:amethyst_cluster", DynamicPlantPatch.caveFloor(-64, 120, 4, 24, 5)),
						DynamicRealmFeature.ore("content:glow_ore", DynamicOreVein.stone(-40, 60, 8, 4)))
				.withPortal(DynamicRealmPortal.of("self", "minecraft:amethyst_shard").withColor(0xb070ff)
						.withParticle("minecraft:end_rod").withSound("minecraft:block.amethyst_block.resonate").withDelay(20))
				.withPlatform("minecraft:smooth_basalt");
	}

	@Test
	void jsonRoundTripKeepsEverything() {
		DynamicDimensionSpec spec = crystalCavern().withSlot(700);
		assertEquals(spec, RealmJson.decode(RealmJson.encode(spec)));
		DynamicDimensionSpec flat = DynamicDimensionSpec.realm(DynamicRealmTerrain.flat("minecraft:bedrock", "minecraft:stone*12",
				"minecraft:snow_block")).withBiome(DynamicRealmBiome.of("tundra")).withSlot(5);
		assertEquals(flat, RealmJson.decode(RealmJson.encode(flat)));
		assertEquals(List.of("minecraft:bedrock", "minecraft:stone*12", "minecraft:snow_block"), flat.terrain().flatLayers());
	}

	@Test
	void reportsEveryProblemAtOnce() {
		var outcome = ValidationProblems.collect(() -> DynamicDimensionSpec.realm(DynamicRealmTerrain.caverns())
				.withSky(DynamicRealmSky.open())
				.withBiome(DynamicRealmBiome.of("a"), DynamicRealmBiome.of("b"), DynamicRealmBiome.of("c"),
						DynamicRealmBiome.of("d"), DynamicRealmBiome.of("e"))
				.withGravity(5F));
		String problems = String.join("\n", outcome.problems());
		assertTrue(problems.contains("enclosed"), problems);
		assertTrue(problems.contains("at most 4 biomes"), problems);
		assertTrue(problems.contains("gravity"), problems);
	}

	@Test
	void anySkyTakesAnySlot() {
		DynamicDimensionSpec open = DynamicDimensionSpec.realm(DynamicRealmTerrain.floatingIslands())
				.withBiome(DynamicRealmBiome.of("sky"));
		assertTrue(open.openSky());
		assertEquals(30, open.withSlot(30).slot());
		assertEquals(0, crystalCavern().withSlot(0).slot());
		assertEquals(DynamicDimensionSpec.SLOTS - 1, crystalCavern().withSlot(DynamicDimensionSpec.SLOTS - 1).slot());
		assertThrows(IllegalArgumentException.class, () -> open.withSlot(DynamicDimensionSpec.SLOTS));
	}

	@Test
	void badReferencesAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> DynamicRealmBiome.of("x").withSky(0x1000000, 0));
		assertThrows(IllegalArgumentException.class, () -> DynamicRealmMob.of("minecraft:zombie", 0, 1, 1));
		assertThrows(IllegalArgumentException.class, () -> DynamicRealmPortal.of("minecraft:obsidian", "x").withDelay(500));
		assertThrows(IllegalArgumentException.class, () -> DynamicRealmFeature.ore("minecraft:stone", null));
	}

	@Test
	void slotsFillThePoolsAndReuseReleasedOnesLast(@TempDir Path directory) throws Exception {
		assertEquals(0, RealmSlots.choose(java.util.Set.of(), List.of(), 32));
		assertEquals(1, RealmSlots.choose(java.util.Set.of(), List.of(0), 32));
		// Released slots are reused (oldest first) before the pool grows.
		java.util.Set<Integer> full = new java.util.HashSet<>();
		for (int slot = 0; slot < 32; slot++) full.add(slot);
		full.remove(4);
		full.remove(27);
		assertEquals(27, RealmSlots.choose(full, List.of(27, 4), 32));
		full.add(4);
		full.add(27);
		assertEquals(32, RealmSlots.choose(full, List.of(), 32));
		java.util.Set<Integer> all = new java.util.HashSet<>();
		for (int slot = 0; slot < DynamicDimensionSpec.SLOTS; slot++) all.add(slot);
		assertEquals(-1, RealmSlots.choose(all, List.of(), 48));
		Path file = directory.resolve(RealmSlots.FILE);
		RealmSlots.writeReleased(file, List.of(4, 27));
		assertEquals(List.of(4, 27), RealmSlots.readReleased(file));
	}

	@Test
	void biomesShareTheLandByWeight() {
		DynamicDimensionSpec spec = crystalCavern();
		int[] counts = new int[2];
		for (int x = 0; x < 600; x++) for (int z = 0; z < 600; z++) counts[RealmBiomeSource.index(spec, 42L, x, z)]++;
		double share = counts[0] / (double) (counts[0] + counts[1]);
		double expected = spec.biomes().get(0).weight() / (double) (spec.biomes().get(0).weight() + spec.biomes().get(1).weight());
		assertTrue(Math.abs(share - expected) < 0.1, "weights expected share " + expected + ", got " + share);
		assertEquals(RealmBiomeSource.index(spec, 42L, 123, -77), RealmBiomeSource.index(spec, 42L, 123, -77));
		int differ = 0;
		for (int x = 0; x < 200; x++) if (RealmBiomeSource.index(spec, 42L, x * 7, 0) != RealmBiomeSource.index(spec, 43L, x * 7, 0)) differ++;
		assertTrue(differ > 0);
	}

	@Test
	void portalInteriorIsAClosedRectangleOfFrame() {
		Map<BlockPos, BlockState> blocks = new HashMap<>();
		for (int x = 0; x <= 3; x++) {
			for (int y = 0; y <= 4; y++) {
				boolean edge = x == 0 || x == 3 || y == 0 || y == 4;
				boolean corner = (x == 0 || x == 3) && (y == 0 || y == 4);
				if (edge && !corner) blocks.put(new BlockPos(x, y, 0), Blocks.CRYING_OBSIDIAN.defaultBlockState());
			}
		}
		BlockGetter level = getter(blocks);
		var frame = (java.util.function.Predicate<BlockPos>) position -> level.getBlockState(position).is(Blocks.CRYING_OBSIDIAN);
		RealmPortals.Lit lit = RealmPortals.shape(level, new BlockPos(2, 3, 0), Direction.Axis.X, frame);
		assertNotNull(lit);
		assertEquals(new BlockPos(1, 1, 0), lit.corner());
		assertEquals(2, lit.width());
		assertEquals(3, lit.height());
		assertEquals(6, lit.cells().size());
		assertNull(RealmPortals.shape(level, new BlockPos(2, 3, 0), Direction.Axis.Z, frame));

		blocks.remove(new BlockPos(3, 2, 0));
		assertNull(RealmPortals.shape(getter(blocks), new BlockPos(1, 1, 0), Direction.Axis.X, frame));
	}

	private static BlockGetter getter(Map<BlockPos, BlockState> blocks) {
		return new BlockGetter() {
			@Override
			public BlockEntity getBlockEntity(BlockPos pos) {
				return null;
			}

			@Override
			public BlockState getBlockState(BlockPos pos) {
				return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
			}

			@Override
			public FluidState getFluidState(BlockPos pos) {
				return getBlockState(pos).getFluidState();
			}

			@Override
			public int getHeight() {
				return 384;
			}

			@Override
			public int getMinY() {
				return -64;
			}
		};
	}
}
