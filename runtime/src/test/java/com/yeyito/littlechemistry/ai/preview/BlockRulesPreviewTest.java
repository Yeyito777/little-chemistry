package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.content.DynamicBlockAttach;
import com.yeyito.littlechemistry.content.DynamicBlockDrops;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockPlacement;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockRotation;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicMaterial;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTool;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class BlockRulesPreviewTest {
	private static final String HASH = "c".repeat(64);

	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void overhangingAndPlacedBlocksGetTheirSheets(@TempDir Path directory) throws Exception {
		var faces = new EnumMap<Direction, DynamicBlockModelFace>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("gold", null));
		var texture = new DynamicBlockTexture("gold", HASH, new DynamicTextureSpec(List.of("E0B030FF", "A07010FF"),
				List.of("0101010101010101", "1010101010101010")));
		var model = new DynamicBlockModel(List.of(texture), "gold", faces, List.of(
				new DynamicBlockModelElement(2, 0, 2, 14, 4, 14, true, faces),
				new DynamicBlockModelElement(5, 4, 5, 11, 30, 11, true, faces),
				new DynamicBlockModelElement(-10, 20, 6, 26, 24, 10, false, faces)));
		var block = new DynamicBlockProperties(DynamicMaterial.METAL, 3, DynamicTool.PICKAXE, false,
				DynamicBlockShape.CUSTOM, false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT)
				.withPlacement(DynamicBlockPlacement.on(DynamicBlockAttach.FLOOR, DynamicBlockAttach.WALL,
						DynamicBlockAttach.CEILING).withSupports("sturdy").withRotation(DynamicBlockRotation.ATTACHED));
		var content = GeneratedContentBuilder.create().texture(texture.texture()).block(block).blockModel(model)
				.rarity(DynamicRarity.COMMON).description("A statue.").build("public final class GeneratedBehaviorImpl {}");

		var sheets = ContentPreview.write(content, directory);

		var files = sheets.stream().map(ContentPreview.Sheet::file).toList();
		assertTrue(files.contains("block-overhang.png"), files.toString());
		assertTrue(files.contains("block-placement.png"), files.toString());
		var placement = javax.imageio.ImageIO.read(directory.resolve("block-placement.png").toFile());
		assertTrue(placement.getWidth() >= 3 * 320, "one view per attach face");
		String out = System.getenv("LC_BLOCK_RULES_PREVIEW_OUT");
		if (out != null) {
			Files.createDirectories(Path.of(out));
			for (String file : files) Files.copy(directory.resolve(file), Path.of(out, file),
					java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}
}
