package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicEntityDisposition;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityMovement;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicVehicleSeat;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.creature.DynamicBossPhase;
import com.yeyito.littlechemistry.creature.DynamicBossSpec;
import com.yeyito.littlechemistry.creature.DynamicBreedingSpec;
import com.yeyito.littlechemistry.creature.DynamicMinions;
import com.yeyito.littlechemistry.creature.DynamicMountSpec;
import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import com.yeyito.littlechemistry.creature.DynamicTamingSpec;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CreaturePreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static DynamicTextureSpec texture(String base, String accent) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 16; x++) row.append((x + y) % 4 == 0 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of(base, accent), rows);
	}

	/** A long body with a head in front (+z) and a tail behind. */
	private static DynamicEntityModel model(DynamicTextureSpec skin) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("skin", null));
		DynamicBlockModel geometry = new DynamicBlockModel(List.of(new DynamicBlockTexture("skin", "2".repeat(64), skin)),
				"skin", faces, List.of(
						new DynamicBlockModelElement(5, 2, 2, 11, 8, 12, false, faces),
						new DynamicBlockModelElement(6, 4, 12, 10, 9, 16, false, faces),
						new DynamicBlockModelElement(7, 4, 0, 9, 6, 2, false, faces)));
		return new DynamicEntityModel(geometry);
	}

	private static GeneratedContentSpec creature(DynamicEntityProperties entity) {
		DynamicTextureSpec skin = texture("305070FF", "A0D0F0FF");
		return GeneratedContentBuilder.create().texture(skin).entity(entity).entityModel(model(skin))
				.rarity(DynamicRarity.RARE).description("Test.").build(DynamicBehaviorSource.completeLegacySource(null));
	}

	private static DynamicEntityProperties base(DynamicEntityMovement movement, DynamicEntityDisposition disposition,
			float width, float height) {
		return new DynamicEntityProperties(movement, disposition, width, height, height * 0.85F, 60.0, 0.3, 6.0, 2.0,
				0.4, 32.0, 10, true, Identifier.parse("minecraft:entity.dolphin.ambient"),
				Identifier.parse("minecraft:entity.dolphin.hurt"), Identifier.parse("minecraft:entity.dolphin.death"),
				List.of());
	}

	private static int count(Path image, int rgb) throws Exception {
		BufferedImage read = ImageIO.read(image.toFile());
		int count = 0;
		for (int y = 0; y < read.getHeight(); y++) {
			for (int x = 0; x < read.getWidth(); x++) if ((read.getRGB(x, y) & 0xFFFFFF) == (rgb & 0xFFFFFF)) count++;
		}
		return count;
	}

	private static void keep(Path sheet, String name) throws Exception {
		String out = System.getenv("LC_CREATURE_PREVIEW_OUT");
		if (out == null) return;
		Files.createDirectories(Path.of(out));
		Files.copy(sheet, Path.of(out).resolve(name), StandardCopyOption.REPLACE_EXISTING);
	}

	@Test
	void serpentSheetShowsBabySwimTiltAndSeats(@TempDir Path directory) throws Exception {
		DynamicEntityProperties serpent = base(DynamicEntityMovement.SWIMMING, DynamicEntityDisposition.PASSIVE, 1.6F, 1.0F)
				.withStyle(DynamicMovementStyle.SWIMMER)
				.withTaming(DynamicTamingSpec.of(0.3, "minecraft:cod"))
				.withBreeding(DynamicBreedingSpec.of("minecraft:tropical_fish").withBabies(0.4, 1200, 1))
				.withMount(DynamicMountSpec.of(0.9, 9.0, 1.0).withSaddle(true).withSwimming(true).withStamina(12, 2.0)
						.withSeats(new DynamicVehicleSeat(0, 0.9, 0.3), new DynamicVehicleSeat(0, 0.9, -0.5)));

		List<ContentPreview.Sheet> sheets = CreaturePreview.write(creature(serpent), directory);

		assertEquals(1, sheets.size());
		Path sheet = directory.resolve("creature.png");
		assertTrue(Files.isRegularFile(sheet));
		assertTrue(count(sheet, 0xFF3030) > 0, "seat markers are drawn");
		keep(sheet, "serpent-creature.png");
	}

	@Test
	void bossSheetShowsEveryPhaseBar(@TempDir Path directory) throws Exception {
		DynamicEntityProperties boss = base(DynamicEntityMovement.FLYING, DynamicEntityDisposition.HOSTILE, 4.0F, 2.5F)
				.withStyle(DynamicMovementStyle.GLIDE)
				.withBoss(DynamicBossSpec.of("blue", "notched_10").withArena(40).withPhases(
						DynamicBossPhase.of("Gathering Storm", 1.0),
						DynamicBossPhase.of("Tempest", 0.6).withColor("purple")
								.withMinions(DynamicMinions.of("minecraft:breeze", 2, 25, 3)),
						DynamicBossPhase.of("Eye of the Storm", 0.25).withColor("white")));

		List<ContentPreview.Sheet> sheets = CreaturePreview.write(creature(boss), directory);

		assertEquals(1, sheets.size());
		assertTrue(sheets.getFirst().shows().contains("boss bars"), sheets.getFirst().shows());
		keep(directory.resolve("creature.png"), "boss-creature.png");
	}

	@Test
	void plainWalkerHasNoSheet(@TempDir Path directory) throws Exception {
		DynamicEntityProperties walker = base(DynamicEntityMovement.GROUND, DynamicEntityDisposition.PASSIVE, 0.9F, 0.9F);
		assertTrue(CreaturePreview.write(creature(walker), directory).isEmpty());
	}
}
