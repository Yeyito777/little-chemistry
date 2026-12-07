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
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DynamicFluidSpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	public static DynamicTextureSpec frame(int size, String a, String b) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < size; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < size; x++) row.append((x + y) % 4 == 0 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of(a, b), rows);
	}

	static DynamicFluidSpec moltenIron() {
		return DynamicFluidSpec.lava(List.of(frame(16, "E0601CFF", "FFB040FF"), frame(16, "D05018FF", "FFC060FF")))
				.withTint(0xFFFFE0C0)
				.withContacts(new DynamicFluidContact("water", "minecraft:iron_block", "minecraft:cobblestone"));
	}

	static DynamicContentDefinition bucket(String name, DynamicFluidSpec fluid) {
		return new DynamicContentDefinition(DynamicContentType.ITEM, name, "Bucket", "A bucket.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), frame(16, "00000000", "A0A0A0FF"), null, null,
				null, DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, fluid);
	}

	@Test
	void catalogRoundTripKeepsEveryFluidField() {
		DynamicFluidSpec spec = moltenIron().withSlot(5).withFog(0xAA3300, 2.5F).withPhysics(0.7F, 7000)
				.withFlow(20, 2, 3, false).withParticle("smoke");
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(bucket("molten_iron_bucket", spec)));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(DynamicContentJson.CURRENT_FORMAT, decoded.format());
		DynamicFluidSpec back = decoded.definitions().getFirst().fluid();
		assertEquals(spec.slot(), back.slot());
		assertEquals(spec.tint(), back.tint());
		assertEquals(spec.fogColor(), back.fogColor());
		assertEquals(spec.fogDistance(), back.fogDistance());
		assertEquals(spec.viscosity(), back.viscosity());
		assertEquals(spec.density(), back.density());
		assertEquals(spec.tickDelay(), back.tickDelay());
		assertEquals(spec.dropOff(), back.dropOff());
		assertEquals(spec.infinite(), back.infinite());
		assertEquals(spec.temperature(), back.temperature());
		assertEquals(spec.particle(), back.particle());
		assertEquals(spec.contacts(), back.contacts());
		assertEquals(spec.still().size(), back.still().size());
		assertArrayEquals(spec.stillPixels().get(1), back.stillPixels().get(1));
	}

	@Test
	void catalogWithoutFluidsStillDecodesAndSharedSlotsAreRejected() {
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(bucket("plain", null)));
		assertNull(DynamicContentJson.decode(encoded).definitions().getFirst().fluid());
		byte[] shared = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(
				bucket("one", moltenIron().withSlot(3)), bucket("two", moltenIron().withSlot(3))));
		assertThrows(IllegalArgumentException.class, () -> DynamicContentJson.decode(shared));
	}

	@Test
	void validationRejectsOutOfRangeValuesAndNonBucketCarriers() {
		assertThrows(IllegalArgumentException.class, () -> DynamicFluidSpec.water(List.of()));
		assertThrows(IllegalArgumentException.class, () -> moltenIron().withPhysics(1.5F, 1000));
		assertThrows(IllegalArgumentException.class, () -> moltenIron().withFlow(5, 9, 4, true));
		assertThrows(IllegalArgumentException.class, () -> moltenIron().withLight(16));
		assertThrows(IllegalArgumentException.class, () -> DynamicFluidSpec.water(List.of(frame(32, "00000000", "FFFFFFFF"))));
		assertThrows(IllegalArgumentException.class, () -> bucket("unassigned", moltenIron()));
		assertThrows(IllegalArgumentException.class, () -> new DynamicContentDefinition(DynamicContentType.ITEM, "stack",
				"Stack", "", DynamicRarity.COMMON, 0L, "0".repeat(64), frame(16, "00000000", "A0A0A0FF"), null, null,
				null, DynamicItemProperties.ordinary(16, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, moltenIron().withSlot(0)));
	}

	@Test
	void flowDistanceAndDerivedFlowFramesFollowTheSpec() {
		DynamicFluidSpec water = DynamicFluidSpec.water(List.of(frame(16, "203080C0", "4060C0C0")));
		assertEquals(7, water.flowDistance());
		assertEquals(3, moltenIron().flowDistance());
		List<int[]> flow = water.flowPixels();
		assertEquals(16, flow.size());
		assertEquals(DynamicFluidSpec.FLOW_SIZE * DynamicFluidSpec.FLOW_SIZE, flow.getFirst().length);
		// Each derived frame scrolls the still frame two pixels down.
		int[] still = water.stillPixels().getFirst();
		assertEquals(still[0], flow.getFirst()[0]);
		assertEquals(still[0], flow.get(1)[2 * DynamicFluidSpec.FLOW_SIZE]);
	}

	@Test
	void tintMultipliesStillPixels() {
		DynamicFluidSpec white = DynamicFluidSpec.water(List.of(frame(16, "FFFFFFFF", "FFFFFFFF"))).withTint(0x80FF0000);
		int pixel = white.stillPixels().getFirst()[0];
		assertEquals(0xFF0000, pixel & 0xFFFFFF);
		assertTrue((pixel >>> 24) >= 0x7F && (pixel >>> 24) <= 0x81);
	}

	@Test
	void slotsPreferNeverUsedThenOldestReleased(@TempDir Path directory) throws Exception {
		List<DynamicContentDefinition> catalog = new ArrayList<>();
		assertEquals(0, DynamicFluidSlots.choose(catalog, List.of()));
		catalog.add(bucket("a", moltenIron().withSlot(0)));
		assertEquals(2, DynamicFluidSlots.choose(catalog, List.of(1)));
		for (int slot = 1; slot < DynamicFluidSpec.SLOTS; slot++) {
			if (slot != 7 && slot != 9) catalog.add(bucket("f" + slot, moltenIron().withSlot(slot)));
		}
		assertEquals(9, DynamicFluidSlots.choose(catalog, List.of(9, 7)));
		catalog.add(bucket("f7", moltenIron().withSlot(7)));
		catalog.add(bucket("f9", moltenIron().withSlot(9)));
		assertEquals(-1, DynamicFluidSlots.choose(catalog, List.of(9, 7)));

		Path file = directory.resolve("fluid-slots.txt");
		DynamicFluidSlots.writeReleased(file, List.of(4, 2));
		assertEquals(List.of(4, 2), DynamicFluidSlots.readReleased(file));
	}
}
