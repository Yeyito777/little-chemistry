package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockDrops;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicMaterial;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.worldgen.DynamicGrowthSpec;
import com.yeyito.littlechemistry.worldgen.DynamicOreVein;
import com.yeyito.littlechemistry.worldgen.DynamicPlantPatch;
import com.yeyito.littlechemistry.worldgen.DynamicStructureLoot;
import com.yeyito.littlechemistry.worldgen.DynamicStructureTemplate;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldgenPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static DynamicTextureSpec speckled(String base, String speck) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 16; x++) row.append((x * 7 + y * 3) % 5 == 0 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of(base, speck), rows);
	}

	private static DynamicTextureSpec sprout(int height) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 16; x++) row.append(y >= 16 - height && Math.abs(x - 8) <= (16 - y) / 4 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", "40B030FF"), rows);
	}

	private static GeneratedContentSpec block(DynamicBlockShape shape, DynamicTextureSpec texture, DynamicWorldgenSpec worldgen) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("main", null));
		DynamicBlockModel model = new DynamicBlockModel(List.of(new DynamicBlockTexture("main", "b".repeat(64), texture)),
				"main", faces, List.of());
		return GeneratedContentBuilder.create().texture(texture)
				.block(new DynamicBlockProperties(DynamicMaterial.STONE, 3F, DynamicTool.PICKAXE, true, shape, false,
						Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT))
				.blockModel(model).rarity(com.yeyito.littlechemistry.content.DynamicRarity.COMMON).description("Test.").worldgen(worldgen)
				.build(DynamicBehaviorSource.completeLegacySource(null));
	}

	private static int count(Path image, java.util.function.IntPredicate match) throws Exception {
		BufferedImage read = ImageIO.read(image.toFile());
		int count = 0;
		for (int y = 0; y < read.getHeight(); y++) for (int x = 0; x < read.getWidth(); x++) if (match.test(read.getRGB(x, y))) count++;
		return count;
	}

	@Test
	void oreSliceStructureAndGrowthRender(@TempDir Path temporary) throws Exception {
		String out = System.getenv("LC_WORLDGEN_PREVIEW_OUT");
		Path directory = out == null ? temporary : Path.of(out);
		Map<String, String> palette = new LinkedHashMap<>();
		palette.put("c", "minecraft:mossy_cobblestone");
		palette.put("p", "minecraft:oak_planks");
		palette.put("s", "minecraft:oak_stairs[facing=east]");
		palette.put("b", "minecraft:barrel[facing=up]");
		palette.put("o", "self");
		palette.put("t", "minecraft:torch");
		DynamicStructureTemplate shrine = DynamicStructureTemplate.surface("shrine", palette, List.of(
				List.of("ccccc", "cpppc", "cpbpc", "cpppc", "ccccc"),
				List.of("c...c", ".....", "..o..", ".....", "c...c"),
				List.of("t...t", ".....", ".....", ".....", "t...t")), 200)
				.withLoot(DynamicStructureLoot.of("self", 1, 3, 1F));
		GeneratedContentSpec ore = block(DynamicBlockShape.FULL_CUBE, speckled("7D7D7DFF", "30C8E8FF"),
				DynamicWorldgenSpec.natural().withOre(DynamicOreVein.stone(-48, 24, 6, 3F).withTriangle()).withStructure(shrine));
		Path ores = directory.resolve("ore");
		var sheets = ContentPreview.write(ore, ores);
		assertTrue(sheets.stream().anyMatch(sheet -> sheet.file().equals("worldgen-ores.png")), sheets::toString);
		assertTrue(sheets.stream().anyMatch(sheet -> sheet.file().equals("worldgen-structure-shrine.png")), sheets::toString);
		int cyan = count(ores.resolve("worldgen-ores.png"), rgb -> (rgb & 0xFF) > 150 && (rgb >> 16 & 0xFF) < 120);
		assertTrue(cyan > 200, "ore pixels in the slice: " + cyan);
		int planks = count(ores.resolve("worldgen-structure-shrine.png"), rgb -> rgb != (PreviewImage.BACKGROUND | 0xFF000000)
				&& rgb != 0xFF303030);
		assertTrue(planks > 20_000, "structure pixels: " + planks);

		GeneratedContentSpec plant = block(DynamicBlockShape.CROSS, sprout(14), DynamicWorldgenSpec.natural()
				.withPatch(DynamicPlantPatch.surface(0.4F, 10, 3))
				.withGrowth(DynamicGrowthSpec.of(List.of(sprout(3), sprout(6), sprout(10)), 5F)));
		Path plants = directory.resolve("plant");
		sheets = ContentPreview.write(plant, plants);
		assertTrue(Files.isRegularFile(plants.resolve("worldgen-growth.png")), sheets::toString);
		assertTrue(Files.isRegularFile(plants.resolve("worldgen-patches.png")), sheets::toString);
		int green = count(plants.resolve("worldgen-growth.png"), rgb -> (rgb >> 8 & 0xFF) > 140 && (rgb >> 16 & 0xFF) < 100);
		assertTrue(green > 500, "plant pixels: " + green);
	}

	@Test
	void treeSheetShowsTheGrownTreeAndRipeFruit(@TempDir Path temporary) throws Exception {
		String out = System.getenv("LC_WORLDGEN_PREVIEW_OUT");
		Path directory = (out == null ? temporary : Path.of(out)).resolve("tree");
		var spec = com.yeyito.littlechemistry.worldgen.TreeGrowthTest.appleSapling().withSlot(-1);
		var sheets = ContentPreview.write(block(DynamicBlockShape.CROSS, sprout(14), spec), directory);
		assertTrue(sheets.stream().anyMatch(sheet -> sheet.file().equals("worldgen-tree.png")), sheets::toString);
		int red = count(directory.resolve("worldgen-tree.png"), rgb -> (rgb >> 16 & 0xFF) > 170 && (rgb >> 8 & 0xFF) < 70
				&& (rgb & 0xFF) < 70);
		int leafy = count(directory.resolve("worldgen-tree.png"), rgb -> (rgb >> 8 & 0xFF) > 110 && (rgb >> 16 & 0xFF) < 100
				&& (rgb & 0xFF) < 80);
		assertTrue(red > 200, "ripe fruit pixels: " + red);
		assertTrue(leafy > 3000, "leaf pixels: " + leafy);
	}
}
