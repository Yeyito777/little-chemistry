package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemComponents;
import com.yeyito.littlechemistry.content.DynamicMaterial;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTool;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicSoundCatalogTest {
	private static final String BEHAVIOR = """
			public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				public GeneratedBehaviorImpl() {}
			}
			""";

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static DynamicContentDefinition block(List<DynamicSound> sounds) {
		DynamicBlockProperties block = new DynamicBlockProperties(DynamicMaterial.METAL, 2.0F, DynamicTool.PICKAXE,
				false, DynamicBlockShape.FULL_CUBE, 0, 0, 0, false, List.of());
		return new DynamicContentDefinition(DynamicContentType.BLOCK, "steam_engine", "Steam Engine", "Chugs.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), null, null, null, block, null, null, BEHAVIOR, null, List.of(),
				null, null, null, null, null, null, null, DynamicItemComponents.NONE, null, sounds);
	}

	@Test
	void catalogRoundTripKeepsSoundsAndOldCatalogsHaveNone() throws IOException {
		DynamicSound steam = DynamicSound.parse(SoundSynthTest.resource("steam_loop.json"));
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 3, List.of(block(List.of(steam))));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(com.yeyito.littlechemistry.content.DynamicContentJson.CURRENT_FORMAT, decoded.format());
		DynamicSound back = decoded.definitions().getFirst().sound("running");
		assertEquals(steam.hash(), back.hash());
		assertEquals(steam.subtitle(), back.subtitle());
		assertEquals(List.of(DynamicSoundRole.BLOCK_LOOP), back.roles());
		assertEquals("running", back.when());
		assertTrue(DynamicContentJson.decode(DynamicContentJson.encode(UUID.randomUUID(), 3, List.of(block(List.of()))))
				.definitions().getFirst().sounds().isEmpty());
	}

	@Test
	void rolesMustFitTheContent() throws IOException {
		DynamicSound song = DynamicSound.parse(SoundSynthTest.resource("music_box.json"));
		IllegalArgumentException wrongKind = assertThrows(IllegalArgumentException.class,
				() -> block(List.of(song)));
		assertTrue(wrongKind.getMessage().contains("jukebox"), wrongKind.getMessage());
	}
}
