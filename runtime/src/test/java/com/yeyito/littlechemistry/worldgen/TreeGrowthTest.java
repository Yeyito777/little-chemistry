package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.google.gson.JsonParser;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Saplings that grow a tree with their own fruit-bearing leaves, and the growth callback. */
public class TreeGrowthTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	static DynamicTextureSpec leaves() {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 16; x++) row.append((x * 5 + y * 3) % 7 == 0 ? '0' : (x + y) % 3 == 0 ? '2' : '1');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", "3A7A2AFF", "4E9A36FF"), rows);
	}

	/** A small round fruit in one corner of the leaf. */
	static DynamicTextureSpec fruit(String color, int size) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 16; x++) row.append(Math.abs(x - 5) + Math.abs(y - 9) <= size ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", color), rows);
	}

	static DynamicTreeSpec appleTree() {
		return DynamicTreeSpec.of("minecraft:oak_log", leaves()).withHeight(4, 6)
				.withCanopy(DynamicTreeSpec.Canopy.BLOB, 2)
				.withFruit(DynamicFruitSpec.of("minecraft:apple",
						List.of(fruit("F4F0F0FF", 1), fruit("8ACB3AFF", 2), fruit("D02020FF", 2)), 20).withCount(1, 2));
	}

	public static DynamicWorldgenSpec appleSapling() {
		return DynamicWorldgenSpec.natural()
				.withGrowth(DynamicGrowthSpec.of(List.of(fruit("40A030FF", 2)), 6F).growsIntoTree(appleTree()))
				.withSlot(5);
	}

	@Test
	void everyCanopyHasATrunkAndLeavesTheTrunkKeepsAlive() {
		for (DynamicTreeSpec.Canopy canopy : DynamicTreeSpec.Canopy.values()) {
			for (int radius = 1; radius <= 4; radius++) {
				DynamicTreeSpec tree = appleTree().withCanopy(canopy, radius).withHeight(3, 9);
				for (long seed = 0; seed < 20; seed++) {
					List<TreeShape.Part> parts = TreeShape.plan(tree, RandomSource.create(seed));
					long logs = parts.stream().filter(TreeShape.Part::log).count();
					assertTrue(logs >= 3 && logs <= 9, canopy + " trunk " + logs);
					for (int y = 0; y < logs; y++) {
						int level = y;
						assertTrue(parts.stream().anyMatch(part -> part.log() && part.x() == 0 && part.z() == 0 && part.y() == level));
					}
					assertTrue(parts.stream().anyMatch(part -> !part.log()), canopy + " has leaves");
					int[] bounds = TreeShape.bounds(parts);
					assertEquals(0, bounds[0], "nothing below the sapling");
					assertTrue(bounds[2] <= radius, canopy + " reach " + bounds[2]);
					for (TreeShape.Part part : parts) {
						if (part.log()) continue;
						assertTrue(part.y() >= 1, "no leaves at ground level");
						assertTrue(part.distance() >= 1 && part.distance() < 7, canopy + " r" + radius + " leaf " + part
								+ " would decay at once");
					}
				}
			}
		}
	}

	@Test
	void plansAreSeededAndHeightsStayInRange() {
		DynamicTreeSpec tree = appleTree();
		assertEquals(TreeShape.plan(tree, RandomSource.create(9)), TreeShape.plan(tree, RandomSource.create(9)));
		for (long seed = 0; seed < 50; seed++) {
			long logs = TreeShape.plan(tree, RandomSource.create(seed)).stream().filter(TreeShape.Part::log).count();
			assertTrue(logs >= 4 && logs <= 6);
		}
	}

	@Test
	void fruitStagesMapOntoTheLeafSprites() {
		DynamicFruitSpec three = appleTree().fruit();
		assertEquals(-1, three.overlayIndex(0));
		assertEquals(0, three.overlayIndex(1));
		assertEquals(2, three.overlayIndex(3));
		DynamicFruitSpec one = DynamicFruitSpec.of("minecraft:apple", List.of(fruit("D02020FF", 2)), 10);
		assertEquals(-1, one.overlayIndex(1), "early stages stay bare with only a ripe picture");
		assertEquals(0, one.overlayIndex(3));
		int[][] sprites = NaturalArt.leaves(appleSapling());
		assertNotNull(sprites);
		assertEquals(4, sprites.length);
		int at = 9 * 16 + 5;
		assertEquals(0xFFD02020, sprites[3][at], "ripe fruit drawn over the leaves");
		assertEquals(0xFF8ACB3A, sprites[2][at]);
		assertFalse(sprites[0][at] == 0xFFD02020, "bare leaves have no fruit");
		for (int[] sprite : sprites) {
			for (int pixel : sprite) assertTrue(pixel == 0 || pixel >>> 24 == 0xFF, "binary alpha");
		}
		assertNull(NaturalArt.leaves(DynamicWorldgenSpec.natural().withGrowth(DynamicGrowthSpec.of(List.of(leaves()), 5F))));
		assertTrue(three.chancePerRandomTick() > 0 && three.chancePerRandomTick() < 1);
	}

	@Test
	void treesSurviveTheCatalogAndOldGrowthStillDecodes() {
		DynamicContentDefinition sapling = DynamicWorldgenSpecTest.block("apple_sapling", DynamicBlockShape.CROSS,
				fruit("40A030FF", 3), appleSapling());
		var decoded = DynamicContentJson.decode(DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(sapling)));
		assertEquals(appleSapling(), decoded.definitions().getFirst().worldgen());
		var json = DynamicWorldgenJson.encode(appleSapling());
		json.getAsJsonObject("growth").remove("tree");
		assertNull(DynamicWorldgenJson.decode(json).growth().tree());
		String old = "{\"slot\":2,\"growth\":{\"stages\":[" + DynamicWorldgenJson.encode(appleSapling())
				.getAsJsonObject("growth").getAsJsonArray("stages").get(0) + "],\"minutesPerStage\":5,\"minLight\":9,"
				+ "\"soil\":[\"#minecraft:dirt\"],\"bonemeal\":true},\"minExperience\":0,\"maxExperience\":0}";
		DynamicGrowthSpec growth = DynamicWorldgenJson.decode(JsonParser.parseString(old).getAsJsonObject()).growth();
		assertNull(growth.tree());
		assertFalse(growth.growsOn());
	}

	@Test
	void limitsAreReported() {
		var outcome = ValidationProblems.collect(() -> new DynamicTreeSpec("minecraft:oak_log", 1, 20,
				DynamicTreeSpec.Canopy.CONE, 6, leaves(), new DynamicFruitSpec("", List.of(), 1, 2, 0, 9)));
		String problems = String.join("\n", outcome.problems());
		for (String expected : List.of("height", "radius", "item id", "stage overlays", "minutesToRipen", "bearing", "count")) {
			assertTrue(problems.contains(expected), expected + " in " + problems);
		}
		var both = ValidationProblems.collect(() -> DynamicGrowthSpec.of(List.of(leaves()), 5F).growsInto("x")
				.growsIntoTree(appleTree()));
		assertTrue(String.join("\n", both.problems()).contains("not both"), both.problems()::toString);
	}

	@Test
	void verifyResolvesTrunkAndFruit() {
		var good = plant(appleSapling().withSlot(-1));
		List<String> fine = ValidationProblems.collect(() -> {
			WorldgenValidation.validate(good, com.yeyito.littlechemistry.content.DynamicContentType.BLOCK, List.of());
			return null;
		}).problems();
		assertTrue(fine.stream().noneMatch(problem -> problem.contains("Tree")), fine::toString);
		DynamicTreeSpec bad = new DynamicTreeSpec("minecraft:not_a_log", 4, 5, DynamicTreeSpec.Canopy.BLOB, 2, leaves(),
				DynamicFruitSpec.of("minecraft:not_an_apple", List.of(fruit("D02020FF", 2)), 10));
		var spec = plant(DynamicWorldgenSpec.natural()
				.withGrowth(DynamicGrowthSpec.of(List.of(leaves()), 5F).growsIntoTree(bad)));
		var outcome = ValidationProblems.collect(() -> {
			WorldgenValidation.validate(spec, com.yeyito.littlechemistry.content.DynamicContentType.BLOCK, List.of());
			return null;
		});
		String problems = String.join("\n", outcome.problems());
		assertTrue(problems.contains("Tree trunk") && problems.contains("Tree fruit"), problems);
	}

	@Test
	void theGrowthCallbackIsABlockCallback() {
		String source = "public final class GeneratedBehaviorImpl implements "
				+ DynamicBehaviorCapability.PLANT_GROWTH.qualifiedInterfaceName()
				+ " { public boolean plantGrow(com.yeyito.littlechemistry.worldgen.DynamicPlantGrowth g) { return false; } }";
		assertTrue(DynamicBehaviorSource.supports(source, DynamicBehaviorCapability.PLANT_GROWTH));
	}

	static com.yeyito.littlechemistry.content.GeneratedContentSpec plant(DynamicWorldgenSpec worldgen) {
		DynamicTextureSpec texture = fruit("40A030FF", 3);
		var faces = new java.util.EnumMap<net.minecraft.core.Direction, com.yeyito.littlechemistry.content.DynamicBlockModelFace>(
				net.minecraft.core.Direction.class);
		for (var direction : net.minecraft.core.Direction.values()) {
			faces.put(direction, new com.yeyito.littlechemistry.content.DynamicBlockModelFace("main", null));
		}
		var model = new com.yeyito.littlechemistry.content.DynamicBlockModel(List.of(
				new com.yeyito.littlechemistry.content.DynamicBlockTexture("main", "b".repeat(64), texture)), "main", faces, List.of());
		return com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder.create().texture(texture)
				.block(new com.yeyito.littlechemistry.content.DynamicBlockProperties(
						com.yeyito.littlechemistry.content.DynamicMaterial.ORGANIC, 0F,
						com.yeyito.littlechemistry.content.DynamicTool.NONE, false, DynamicBlockShape.CROSS, false,
						net.minecraft.world.item.Rarity.COMMON, 0, 0, 0, false, List.of(),
						com.yeyito.littlechemistry.content.DynamicBlockDrops.DEFAULT))
				.blockModel(model).rarity(com.yeyito.littlechemistry.content.DynamicRarity.COMMON).description("Test.")
				.worldgen(worldgen).build(DynamicBehaviorSource.completeLegacySource(null));
	}
}
