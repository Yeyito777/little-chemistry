package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.SharedConstants;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rules the creation audit found unstated or needlessly narrow. */
final class CreationRulesTest {
	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void anyOptionlessVanillaParticleIsAccepted() {
		assertSame(ParticleTypes.LAVA, DynamicParticleType.vanilla("lava"));
		assertSame(ParticleTypes.SOUL_FIRE_FLAME, DynamicParticleType.vanilla("minecraft:soul_fire_flame"));
		assertEquals("lava", DynamicParticleEmitter.normalizeParticle("lava"));
		IllegalArgumentException dust = assertThrows(IllegalArgumentException.class,
				() -> DynamicParticleType.vanilla("dust"));
		assertTrue(dust.getMessage().contains("lava"), dust.getMessage());
	}

	@Test
	void wornImplementsCarryDurabilityWithoutBeingTools() {
		DynamicItemProperties fan = implement(1, 120);
		assertEquals(120, fan.durability());
		assertThrows(IllegalArgumentException.class, () -> implement(16, 120));
		assertThrows(IllegalArgumentException.class, () -> implement(1, 0));

		DynamicContentDefinition definition = new DynamicContentDefinition(DynamicContentType.ITEM, "reed_fan",
				"Reed Fan", 0L, "0".repeat(64), null, null, fan, null, DynamicBehaviorSource.completeLegacySource(null));
		DynamicContentDefinition decoded = DynamicContentJson.decode(
				DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(definition))).definitions().getFirst();
		assertEquals(120, decoded.item().durability());
		assertEquals(DynamicCraftingUse.DAMAGE, decoded.item().craftingUse());
	}

	@Test
	void descriptionsFitTwoHundredCharactersAndSayTheLimitWhenTheyDoNot() {
		String fits = "a".repeat(DynamicContentDefinition.MAX_DESCRIPTION_CHARS);
		assertEquals(fits, DynamicContentDefinition.normalizeDescription(fits));
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
				() -> DynamicContentDefinition.normalizeDescription(fits + "a"));
		assertTrue(failure.getMessage().contains("201 characters; the limit is 200"), failure.getMessage());
	}

	@Test
	void collectedProblemsAreReportedTogether() {
		ValidationProblems.Outcome<String> outcome = ValidationProblems.collect(() -> {
			ValidationProblems.report("first");
			ValidationProblems.report("second");
			return "built";
		});
		assertEquals("built", outcome.value());
		assertEquals(List.of("first", "second"), outcome.problems());
		assertThrows(IllegalArgumentException.class, () -> ValidationProblems.report("outside collect"));
		assertDoesNotThrow(() -> ValidationProblems.collect(() -> null));
	}

	private static DynamicItemProperties implement(int maxStack, int durability) {
		return new DynamicItemProperties(DynamicItemType.ITEM, DynamicHeldType.REGULAR, maxStack, Rarity.COMMON, false,
				0, 0.0, DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0, durability, 0, 0, null, null,
				DynamicCraftingUse.DAMAGE);
	}
}
