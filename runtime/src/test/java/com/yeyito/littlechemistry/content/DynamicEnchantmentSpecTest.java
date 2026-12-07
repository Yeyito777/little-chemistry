package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DynamicEnchantmentSpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	public static DynamicEnchantmentSpec magnetism() {
		return DynamicEnchantmentSpec.of("Magnetism", 3, List.of("#minecraft:enchantable/armor", "#minecraft:foot_armor"),
				List.of("feet")).withWeight(2).withCosts(10, 10, 40, 10).withAnvilCost(4)
				.withEffects("{\"minecraft:damage\":[{\"effect\":{\"type\":\"minecraft:add\",\"value\":1.0}}]}");
	}

	public static DynamicContentDefinition tome(String name, DynamicEnchantmentSpec spec) {
		return new DynamicContentDefinition(DynamicContentType.ITEM, name, "Tome", "A tome.",
				DynamicRarity.RARE, 0L, "0".repeat(64), DynamicFluidSpecTest.frame(16, "00000000", "6040A0FF"), null, null,
				null, DynamicItemProperties.ordinary(1, Rarity.RARE, true, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null, DynamicItemComponents.NONE, null, List.of(), null, null, spec);
	}

	@Test
	void defaultsAreAnUncommonTableEnchantment() {
		DynamicEnchantmentSpec spec = DynamicEnchantmentSpec.of("Frost Bite", 2, List.of("#minecraft:enchantable/sword"),
				List.of("mainhand"));
		assertEquals(-1, spec.slot());
		assertEquals(5, spec.weight());
		assertTrue(spec.enchantingTable() && spec.tradeable() && spec.randomLoot());
		assertFalse(spec.treasure() || spec.curse());
		assertEquals("{}", spec.effects());
		assertEquals(5, spec.minCost(1));
		assertEquals(65, spec.maxCost(2));
		assertEquals(spec.supportedItems(), spec.effectivePrimaryItems());
	}

	@Test
	void treasureLeavesTheTableAndTargetsAreNormalized() {
		DynamicEnchantmentSpec spec = DynamicEnchantmentSpec.of("Curse of Rust", 1, List.of("SHEARS", "#Enchantable/Durability"),
				List.of("ANY")).asCurse().asTreasure();
		assertFalse(spec.enchantingTable());
		assertTrue(spec.curse() && spec.treasure());
		assertEquals(List.of("minecraft:shears", "#minecraft:enchantable/durability"), spec.supportedItems());
		assertEquals(List.of("any"), spec.slots());
	}

	@Test
	void invalidFieldsAreAllReported() {
		var outcome = ValidationProblems.collect(() -> new DynamicEnchantmentSpec(-1, "", 11, List.of(),
				List.of("#little_chemistry:wands"), 0, 30, 0, 10, 0, 4, List.of("pocket"), false, false, true, true,
				true, List.of(), List.of(), "[1]", 1));
		List<String> problems = outcome.problems();
		assertTrue(problems.contains("An enchantment needs a name"), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.startsWith("Enchantment maxLevel")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("#little_chemistry:wands")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("max cost is below its min cost")), problems.toString());
		assertTrue(problems.stream().anyMatch(problem -> problem.contains("pocket")), problems.toString());
		assertTrue(problems.contains("Enchantment effects must be a JSON object"), problems.toString());
		assertTrue(problems.contains("Enchantment weight must be 1-1024"), problems.toString());
	}

	@Test
	void catalogRoundTripKeepsEveryEnchantmentField() {
		DynamicEnchantmentSpec spec = magnetism().withSlot(7).withPrimaryItems("#minecraft:enchantable/foot_armor")
				.asTreasure().withExclusive("minecraft:mending", "#minecraft:exclusive_set/boots")
				.withTags("minecraft:prevents_ice_melting").withBookLevel(2).withAvailability(false, true, false);
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(tome("tome_of_magnetism", spec)));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(DynamicContentJson.CURRENT_FORMAT, decoded.format());
		assertEquals(spec, decoded.definitions().getFirst().enchantment());
	}

	@Test
	void onlyAnOrdinaryUnstackableItemMayBeATomeAndItNeedsItsSlot() {
		assertThrows(IllegalArgumentException.class, () -> tome("unbound", magnetism()));
		assertThrows(IllegalArgumentException.class, () -> new DynamicContentDefinition(DynamicContentType.ITEM, "stack",
				"Tome", "A tome.", DynamicRarity.RARE, 0L, "0".repeat(64), DynamicFluidSpecTest.frame(16, "00000000", "6040A0FF"),
				null, null, null, DynamicItemProperties.ordinary(16, Rarity.RARE, true, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null, DynamicItemComponents.NONE, null, List.of(), null, null, magnetism().withSlot(0)));
	}

	@Test
	void twoTomesMayNotShareACarrier() {
		List<DynamicContentDefinition> catalog = List.of(tome("a", magnetism().withSlot(3)), tome("b", magnetism().withSlot(3)));
		assertThrows(IllegalArgumentException.class, () -> DynamicEnchantmentSlots.validateCatalog(catalog));
	}

	@Test
	void freshCarriersComeFirstThenTheOldestRelease() {
		List<DynamicContentDefinition> catalog = new ArrayList<>();
		catalog.add(tome("a", magnetism().withSlot(0)));
		assertEquals(1, DynamicEnchantmentSlots.choose(catalog, List.of()));
		assertEquals(2, DynamicEnchantmentSlots.choose(catalog, List.of(1)));
		for (int slot = 1; slot < DynamicEnchantmentSpec.SLOTS; slot++) catalog.add(tome("t" + slot, magnetism().withSlot(slot)));
		assertEquals(-1, DynamicEnchantmentSlots.choose(catalog, List.of()));
		catalog.removeIf(definition -> definition.enchantment().slot() == 9 || definition.enchantment().slot() == 4);
		assertEquals(9, DynamicEnchantmentSlots.choose(catalog, List.of(9, 4)));
	}
}
