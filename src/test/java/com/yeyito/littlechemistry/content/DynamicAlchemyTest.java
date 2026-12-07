package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class DynamicAlchemyTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	public static DynamicTextureSpec icon(int size) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < size; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < size; x++) row.append(x > 2 && x < size - 3 && y > 2 && y < size - 3 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", "C0C8D0FF"), rows);
	}

	public static DynamicEffectSpec quicksilver() {
		return DynamicEffectSpec.harmful("quicksilver_poisoning", "Quicksilver Poisoning", 0xB8C4CC, icon(18))
				.withAttribute("movement_speed", -0.15, "add_multiplied_total")
				.withAttribute("minecraft:scale", -0.25, "add_multiplied_base")
				.withPulse(-1, false).withTickInterval(30).withParticle("ash");
	}

	public static DynamicPotionSpec haste() {
		return DynamicPotionSpec.of("clockwork_haste", "Clockwork Haste",
						new DynamicPotionEffect("quicksilver_poisoning", 600, 1), new DynamicPotionEffect("minecraft:speed", 1200, 0))
				.brewedFrom("minecraft:awkward", "clockwork_dust").withColor(0xD4A017);
	}

	public static DynamicContentDefinition item(String name, DynamicAlchemy alchemy) {
		return new DynamicContentDefinition(DynamicContentType.ITEM, name, "Dust", "A dust.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), icon(16), null, null,
				null, DynamicItemProperties.ordinary(64, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null, DynamicItemComponents.NONE, alchemy);
	}

	public static DynamicAlchemy bound(int effectSlot, int potionSlot) {
		return new DynamicAlchemy(List.of(quicksilver()), List.of(haste())).withSlots(List.of(effectSlot), List.of(potionSlot));
	}

	@Test
	void catalogRoundTripKeepsEveryEffectAndPotionField() {
		DynamicAlchemy alchemy = bound(5, 9);
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(item("clockwork_dust", alchemy)));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(DynamicContentJson.CURRENT_FORMAT, decoded.format());
		DynamicAlchemy back = decoded.definitions().getFirst().alchemy();
		DynamicEffectSpec effect = back.effects().getFirst();
		DynamicEffectSpec original = alchemy.effects().getFirst();
		assertEquals(original.id(), effect.id());
		assertEquals(5, effect.slot());
		assertEquals(original.displayName(), effect.displayName());
		assertEquals(original.category(), effect.category());
		assertEquals(original.color(), effect.color());
		assertEquals(original.attributes(), effect.attributes());
		assertEquals("minecraft:movement_speed", effect.attributes().getFirst().attribute());
		assertEquals(original.pulse(), effect.pulse());
		assertEquals(30, effect.tickInterval());
		assertEquals("ash", effect.particle());
		assertArrayEquals(original.iconPixels(), effect.iconPixels());
		DynamicPotionSpec potion = back.potions().getFirst();
		assertEquals(alchemy.potions().getFirst(), potion);
		assertEquals("little_chemistry:quicksilver_poisoning", potion.effects().getFirst().effect());
		assertEquals("little_chemistry:clockwork_dust", potion.recipes().getFirst().reagent());
		assertEquals(0xD4A017, potion.color());
	}

	@Test
	void olderCatalogsAndDefinitionsWithoutAlchemyStillLoad() {
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(item("plain", null)));
		assertNull(DynamicContentJson.decode(encoded).definitions().getFirst().alchemy());
		assertNull(item("empty", DynamicAlchemy.NONE).alchemy());
	}

	@Test
	void catalogRejectsSharedCarriersAndDuplicateIds() {
		byte[] sharedSlot = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(
				item("one", bound(3, 1)), item("two", new DynamicAlchemy(List.of(quicksilver().withSlot(3)), List.of()))));
		assertThrows(IllegalArgumentException.class, () -> DynamicContentJson.decode(sharedSlot));
		byte[] sharedId = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(
				item("one", bound(3, 1)), item("two", bound(4, 2))));
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> DynamicContentJson.decode(sharedId));
		assertEquals("Effect id 'quicksilver_poisoning' is defined by both one and two", error.getMessage());
	}

	@Test
	void specValidationNamesTheProblem() {
		assertThrows(IllegalArgumentException.class, () -> DynamicEffectSpec.harmful("Bad Id", "X", 0, icon(18)));
		assertThrows(IllegalArgumentException.class, () -> DynamicEffectSpec.harmful("effect_3", "X", 0, icon(18)));
		assertThrows(IllegalArgumentException.class, () -> DynamicEffectSpec.harmful("odd", "X", 0, icon(16)));
		assertThrows(IllegalArgumentException.class, () -> DynamicEffectSpec.harmful("odd", "100% Pain", 0, icon(18)));
		assertThrows(IllegalArgumentException.class, () -> DynamicEffectSpec.harmful("odd", "X", 0x1000000, icon(18)));
		assertThrows(IllegalArgumentException.class, () -> quicksilver().withAttribute("scale", 1, "add_value"));
		assertThrows(IllegalArgumentException.class, () -> quicksilver().withAttribute("gravity", 1, "multiply"));
		assertThrows(IllegalArgumentException.class, () -> quicksilver().withTickInterval(0));
		assertThrows(IllegalArgumentException.class, () -> DynamicPotionSpec.of("p", "P"));
		assertThrows(IllegalArgumentException.class, () -> haste().brewedFrom("clockwork_haste", "minecraft:redstone"));
		assertThrows(IllegalArgumentException.class, () -> new DynamicAlchemy(List.of(quicksilver(), quicksilver()), List.of()));
		// An unbound effect cannot be committed.
		assertThrows(IllegalArgumentException.class, () -> item("unbound",
				new DynamicAlchemy(List.of(quicksilver()), List.of())));
	}

	@Test
	void displayNameReagentsPointToTheIdentifier() {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> new DynamicBrewingRecipe("minecraft:awkward", "little_chemistry:Moon Cheese Of Low Gravity"));
		assertEquals("Invalid reagent id: little_chemistry:Moon Cheese Of Low Gravity; generated content is named by its "
				+ "identifier, e.g. little_chemistry:moon_cheese_of_low_gravity", error.getMessage());
	}

	@Test
	void smallIconsAreDoubled() {
		DynamicEffectSpec small = DynamicEffectSpec.beneficial("tiny", "Tiny", 0x00FF00, icon(9));
		int[] pixels = small.iconPixels();
		assertEquals(18 * 18, pixels.length);
		int[] source = icon(9).argb();
		assertEquals(source[4 * 9 + 4], pixels[9 * 18 + 9]);
		assertEquals(source[4 * 9 + 4], pixels[8 * 18 + 8]);
		assertEquals(source[0], pixels[1 * 18 + 1]);
	}

	@Test
	void slotsPreferNeverUsedThenOldestReleased(@TempDir Path directory) throws Exception {
		List<DynamicContentDefinition> catalog = new ArrayList<>();
		catalog.add(item("a", bound(0, 0)));
		assertEquals(List.of(2, 3), DynamicAlchemySlots.choose(catalog, DynamicAlchemySlots.Pool.EFFECT, List.of(1), 2));
		assertEquals(List.of(1), DynamicAlchemySlots.choose(catalog, DynamicAlchemySlots.Pool.POTION, List.of(), 1));
		assertEquals(DynamicEffectSpec.SLOTS - 1, DynamicAlchemySlots.free(catalog, DynamicAlchemySlots.Pool.EFFECT));
		assertNull(DynamicAlchemySlots.choose(catalog, DynamicAlchemySlots.Pool.EFFECT, List.of(), DynamicEffectSpec.SLOTS));
		List<Integer> all = DynamicAlchemySlots.choose(catalog, DynamicAlchemySlots.Pool.EFFECT, List.of(7, 5),
				DynamicEffectSpec.SLOTS - 1);
		assertEquals(List.of(7, 5), all.subList(all.size() - 2, all.size()));

		Path file = directory.resolve("effect-slots.txt");
		DynamicAlchemySlots.writeReleased(file, DynamicAlchemySlots.release(List.of(4, 2), List.of(4, 9)));
		assertEquals(List.of(2, 4, 9), DynamicAlchemySlots.readReleased(file, DynamicAlchemySlots.Pool.EFFECT));
	}

	@Test
	void unregisteredAttributesAreCaughtByRequireRegistered() {
		new DynamicEffectAttribute("gravity", -0.04, "add_value").requireRegistered();
		assertThrows(IllegalArgumentException.class,
				() -> new DynamicEffectAttribute("minecraft:not_an_attribute", 1, "add_value").requireRegistered());
	}
}
