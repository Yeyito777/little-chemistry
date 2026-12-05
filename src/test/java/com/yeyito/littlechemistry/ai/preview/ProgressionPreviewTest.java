package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ProgressionPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void commitAndVerifyBuildKeepTheProgression() throws Exception {
		GeneratedContentSpec content = gemcutterBench();
		com.yeyito.littlechemistry.content.DynamicContentDefinition definition =
				com.yeyito.littlechemistry.content.GeneratedDefinitions.check(
						com.yeyito.littlechemistry.content.DynamicContentType.BLOCK, null, "Gemcutter Bench", content, List.of());
		assertEquals(content.progression(), definition.progression());
	}

	@Test
	void tradesAdvancementsQuestsAndLootRender(@TempDir Path temporary) throws Exception {
		String out = System.getenv("LC_PROGRESSION_PREVIEW_OUT");
		Path directory = out == null ? temporary : Path.of(out);
		GeneratedContentSpec content = gemcutterBench();
		var sheets = ContentPreview.write(content, directory);
		List<String> files = sheets.stream().map(ContentPreview.Sheet::file).toList();
		for (String expected : List.of("progression-trades.png", "progression-advancements.png", "progression-quests.png",
				"progression-loot.png")) {
			assertTrue(files.contains(expected), files.toString());
		}
		BufferedImage trades = ImageIO.read(directory.resolve("progression-trades.png").toFile());
		int blue = 0;
		for (int y = 0; y < trades.getHeight(); y++) for (int x = 0; x < trades.getWidth(); x++) {
			if ((trades.getRGB(x, y) & 0xFFFFFF) == 0x3060C0) blue++;
		}
		assertTrue(blue > 200, "self icon drawn in the trade rows: " + blue);
	}

	private static GeneratedContentSpec gemcutterBench() throws java.io.IOException {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) rows.add("0110".repeat(4));
		DynamicTextureSpec texture = new DynamicTextureSpec(List.of("3060C0FF", "E0C060FF"), rows);
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("main", null));
		DynamicBlockModel model = new DynamicBlockModel(List.of(com.yeyito.littlechemistry.ai.generation.GeneratedContentApi.modelTexture("main", texture)),
				"main", faces, List.of());
		GeneratedContentSpec content = GeneratedContentBuilder.create().texture(texture)
				.block(DynamicBlockProperties.DEFAULT).blockModel(model)
				.rarity(com.yeyito.littlechemistry.content.DynamicRarity.COMMON).description("A gem cutting table.")
				.progression(com.yeyito.littlechemistry.progression.DynamicProgressionSpecTestAccess.gemcutter())
				.build(DynamicBehaviorSource.completeLegacySource(null));
		return content;
	}
}
