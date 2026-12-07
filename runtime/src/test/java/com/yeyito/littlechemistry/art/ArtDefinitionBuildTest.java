package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBreakingPower;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicCraftingUse;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemType;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.GeneratedDefinitions;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Paintings and patterns go through the one spec-to-definition build that verify and commit share. */
class ArtDefinitionBuildTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static GeneratedContentSpec print() {
		DynamicItemProperties item = new DynamicItemProperties(
				DynamicItemType.ITEM, DynamicHeldType.REGULAR, 1, Rarity.COMMON, false, 0, 0.0,
				DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0,
				0, 0, 0, null, null, DynamicCraftingUse.CONSUME, 0);
		return GeneratedContentBuilder.create().texture(ArtFixtures.landscape(32, 32)).item(item)
				.rarity(DynamicRarity.COMMON).description("A painted vale.")
				.painting(DynamicPaintingSpec.of("vale", "Vale", 2, 2, ArtFixtures.landscape(32, 32)))
				.bannerPattern(DynamicBannerPatternSpec.of("wyrm", "Wyrm", ArtFixtures.mask(20, 40)))
				.build(DynamicBehaviorSource.completeLegacySource(null));
	}

	@Test
	void theSharedBuildCarriesArtAndBindsFreeCarriers() throws Exception {
		DynamicContentDefinition first = GeneratedDefinitions.check(DynamicContentType.ITEM, null, "Vale Print", print(),
				List.of());
		assertNotNull(first.art(), "art must reach the definition the commit builds");
		assertEquals(0, first.art().paintings().getFirst().slot());
		assertEquals(0, first.art().patterns().getFirst().slot());

		DynamicContentDefinition taken = ArtCatalogTest.item("other_print", ArtCatalogTest.art(0, 0));
		DynamicContentDefinition second = GeneratedDefinitions.check(DynamicContentType.ITEM, null, "Vale Print", print(),
				List.of(taken));
		assertEquals(1, second.art().paintings().getFirst().slot());
		assertEquals(1, second.art().patterns().getFirst().slot());
	}
}
