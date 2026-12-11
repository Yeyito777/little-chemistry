package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicWorkstationSlotIconTest {
	@Test
	void resolvesGuiSpriteIdsAndGeneralLegacyItemAliases() {
		Identifier lapis = Identifier.parse("minecraft:container/slot/lapis_lazuli");

		assertEquals(lapis, DynamicWorkstationSlotIcon.resolve("minecraft:container/slot/lapis_lazuli"));
		assertEquals(lapis, DynamicWorkstationSlotIcon.resolve("minecraft:item/lapis_lazuli"));
		assertEquals(lapis, DynamicWorkstationSlotIcon.resolve("minecraft:item/empty_slot_lapis_lazuli"));
		assertEquals(lapis, DynamicWorkstationSlotIcon.resolve(
				"minecraft:textures/gui/sprites/container/slot/lapis_lazuli.png"));
		assertNotNull(DynamicWorkstationSlotIcon.resolve("minecraft:container/slot/amethyst_shard"));
		assertNull(DynamicWorkstationSlotIcon.resolve("minecraft:container/slot/definitely_missing"));
	}

	@Test
	void namesTheGameSilhouettesWithoutClientArtAndShipsItsOwn() {
		// A dedicated server has no client art to scan: the game's silhouettes are listed by name.
		assertTrue(DynamicWorkstationSlotIcon.availableIds().contains(Identifier.parse("minecraft:container/slot/potion")));
		assertTrue(DynamicWorkstationSlotIcon.availableIds().contains(Identifier.parse("minecraft:container/slot/ingot")));
		for (String own : new String[] {"fuel", "bucket", "seeds"}) {
			assertNotNull(DynamicWorkstationSlotIcon.resolve("little_chemistry_runtime:container/slot/" + own), own);
		}
	}
}
