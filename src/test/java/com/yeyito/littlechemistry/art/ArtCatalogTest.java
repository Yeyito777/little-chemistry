package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBreakingPower;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicCraftingUse;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemType;
import com.yeyito.littlechemistry.content.DynamicTool;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ArtCatalogTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicContentDefinition item(String name, DynamicArtSpec art) {
		DynamicItemProperties item = new DynamicItemProperties(
				DynamicItemType.ITEM, DynamicHeldType.REGULAR, 16, Rarity.COMMON, false, 0, 0.0,
				DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0,
				0, 0, 0, null, null, DynamicCraftingUse.CONSUME, 0);
		DynamicContentDefinition base = new DynamicContentDefinition(
				DynamicContentType.ITEM, name, name, 0L, "0".repeat(64), null, null, item, null,
				DynamicBehaviorSource.completeLegacySource(null));
		return new DynamicContentDefinition(base.type(), base.name(), base.displayName(), base.description(),
				base.rarityTier(), base.textureSeed(), base.textureHash(), base.texture(), base.armorDisplayTextureHash(),
				base.armorDisplayTexture(), base.block(), base.item(), base.armor(), base.behaviorSource(),
				base.blockModel(), base.customParticles(), base.workstation(), base.entity(), base.entityModel(),
				base.itemVisuals(), base.storage(), base.armorGeometry(), base.fluid(), base.components(), base.alchemy(),
				base.sounds(), base.playerForm(), base.abilities(), base.enchantment(), base.worldgen(),
				base.renderFx(), base.connections(), base.transport(), base.fx(), base.weather(), base.screens(), base.progression(), base.dimension(), art);
	}

	static DynamicArtSpec art(int paintingSlot, int patternSlot) {
		return new DynamicArtSpec(
				List.of(DynamicPaintingSpec.of("vale_" + paintingSlot, "Vale", 2, 2, ArtFixtures.landscape(32, 32))
						.withSlot(paintingSlot)),
				List.of(DynamicBannerPatternSpec.of("wyrm_" + patternSlot, "Wyrm", ArtFixtures.mask(20, 40))
						.withSlot(patternSlot)));
	}

	@Test
	void catalogRoundTripKeepsArt() {
		DynamicContentDefinition definition = item("vale_print", art(3, 1));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(
				DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(definition)));
		assertEquals(definition.art(), decoded.definitions().getFirst().art());
	}

	@Test
	void catalogsWithoutArtStayWithoutIt() {
		DynamicContentDefinition definition = item("plain", null);
		assertNull(DynamicContentJson.decode(DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(definition)))
				.definitions().getFirst().art());
		assertNull(item("empty", DynamicArtSpec.NONE).art());
	}

	@Test
	void sharedCarrierSlotsAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> DynamicArtSlots.validateCatalog(
				List.of(item("a", art(3, 1)), item("b", art(3, 2)))));
		DynamicArtSlots.validateCatalog(List.of(item("a", art(3, 1)), item("b", art(4, 2))));
	}

	@Test
	void unboundArtCannotBeCommitted() {
		assertThrows(IllegalArgumentException.class, () -> item("x", art(-1, 1)));
	}

	@Test
	void verificationReportsTakenIdsAndBudget() {
		DynamicContentDefinition existing = item("first", art(0, 0));
		DynamicArtSpec art = new DynamicArtSpec(List.of(DynamicPaintingSpec.of("vale_0", "Again", 2, 2,
				ArtFixtures.landscape(32, 32))), List.of());
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> ArtVerification.validateArt(art, "second", List.of(existing)));
		org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains("already belongs to first"), error.getMessage());
		ArtVerification.validateArt(art, "first", List.of(existing));
	}
}
