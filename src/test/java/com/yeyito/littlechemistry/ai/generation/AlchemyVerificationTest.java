package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicAlchemyTest;
import com.yeyito.littlechemistry.content.DynamicBreakingPower;
import com.yeyito.littlechemistry.content.DynamicCraftingUse;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicFoodEffect;
import com.yeyito.littlechemistry.content.DynamicFoodProperties;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemType;
import com.yeyito.littlechemistry.content.DynamicPotionEffect;
import com.yeyito.littlechemistry.content.DynamicPotionSpec;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlchemyVerificationTest {
	private static final String PLAIN = "public final class GeneratedBehaviorImpl implements "
			+ "com.yeyito.littlechemistry.behavior.DynamicBehavior { public GeneratedBehaviorImpl() {} }";
	private static final String TICKING = "public final class GeneratedBehaviorImpl implements "
			+ "com.yeyito.littlechemistry.behavior.DynamicBehavior, com.yeyito.littlechemistry.behavior.EffectTickBehavior {"
			+ " public GeneratedBehaviorImpl() {} public boolean effectTick("
			+ "com.yeyito.littlechemistry.behavior.DynamicEffectContext effect) { return true; } }";
	private static final DynamicItemProperties DUST = DynamicItemProperties.ordinary(64, Rarity.COMMON, false, 0, 0);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static GeneratedContentBuilder builder(DynamicItemProperties item) {
		return GeneratedContentBuilder.create().texture(DynamicAlchemyTest.icon(16)).item(item)
				.rarity(DynamicRarity.COMMON).description("A dust.");
	}

	private static DynamicTextureSpec speck() {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 18; y++) rows.add(y == 9 ? "000000000100000000" : "0".repeat(18));
		return new DynamicTextureSpec(List.of("00000000", "FF0000FF"), rows);
	}

	@Test
	void validContentPasses() {
		GeneratedContentSpec spec = builder(DUST).effect(DynamicAlchemyTest.quicksilver())
				.potion(DynamicAlchemyTest.haste()).build(TICKING);
		assertEquals(List.of(), AlchemyVerification.validate("clockwork_dust", spec, TICKING, List.of()));
	}

	@Test
	void everyBrokenReferenceIsReportedTogether() {
		DynamicEffectSpec faint = DynamicEffectSpec.harmful("faint", "Faint", 0x112233, speck())
				.withParticle("custom:missing");
		DynamicPotionSpec potion = DynamicPotionSpec.of("odd_brew", "Odd Brew",
						new DynamicPotionEffect("nowhere", 100, 0), new DynamicPotionEffect("minecraft:not_real", 100, 0))
				.brewedFrom("minecraft:not_a_potion", "minecraft:not_an_item")
				.brewedFrom("ghost_potion", "someone_elses_dust");
		DynamicFoodProperties food = new DynamicFoodProperties(2, 0.1F, 1.6F, false, List.of(
				new DynamicFoodEffect(Identifier.parse("little_chemistry:unknown_effect"), 5, 0, 1, false, true, true)));
		DynamicItemProperties item = new DynamicItemProperties(DynamicItemType.FOOD, DynamicHeldType.REGULAR, 64,
				Rarity.COMMON, false, 0, 0, DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0, 0, 0, 0, food, null,
				DynamicCraftingUse.CONSUME, 0);
		GeneratedContentSpec spec = builder(item).effect(faint).potion(potion).build(PLAIN);
		String all = String.join("\n", AlchemyVerification.validate("odd_dust", spec, PLAIN, List.of()));
		for (String expected : List.of("only 1 visible pixels", "custom:missing", "little_chemistry:nowhere",
				"minecraft:not_real", "minecraft:not_a_potion", "minecraft:not_an_item", "little_chemistry:ghost_potion",
				"little_chemistry:someone_elses_dust", "little_chemistry:unknown_effect")) {
			assertTrue(all.contains(expected), "missing '" + expected + "' in:\n" + all);
		}
	}

	@Test
	void effectCallbacksNeedAnEffect() {
		List<String> problems = AlchemyVerification.validate("plain", builder(DUST).build(TICKING), TICKING, List.of());
		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.getFirst().startsWith("Effect callbacks"));
	}

	@Test
	void idsTakenByOtherContentAreRejectedButReinventionReplacesThem() {
		var existing = DynamicAlchemyTest.item("older_dust", DynamicAlchemyTest.bound(0, 0));
		GeneratedContentSpec again = builder(DUST).effect(DynamicAlchemyTest.quicksilver())
				.potion(DynamicAlchemyTest.haste().brewedFrom("minecraft:awkward", "older_dust")).build(PLAIN);
		String all = String.join("\n", AlchemyVerification.validate("clockwork_dust", again, PLAIN, List.of(existing)));
		assertTrue(all.contains("already defines an effect"), all);
		assertTrue(all.contains("already defines a potion"), all);
		assertTrue(all.contains("already makes little_chemistry:clockwork_haste"), all);
		// Re-inventing the same content replaces it, so its own ids are free; clockwork_dust then names no content.
		List<String> replaced = AlchemyVerification.validate("older_dust", again, PLAIN, List.of(existing));
		assertEquals(1, replaced.size(), replaced.toString());
		assertTrue(replaced.getFirst().contains("reagent little_chemistry:clockwork_dust"), replaced.toString());
	}
}
