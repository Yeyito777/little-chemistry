package com.yeyito.littlechemistry.content;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DynamicArmorDisplayTextureSpecTest {
	@Test
	void rendersNativeHumanoidEquipmentDimensions() throws Exception {
		DynamicArmorDisplayTextureSpec texture = new DynamicArmorDisplayTextureSpec(
				List.of("00000000", "A0C0E0FF"),
				java.util.stream.IntStream.range(0, 32)
						.mapToObj(y -> "1".repeat(32) + "0".repeat(32)).toList());

		var image = ImageIO.read(new ByteArrayInputStream(texture.renderPng()));

		assertEquals(64, image.getWidth());
		assertEquals(32, image.getHeight());
	}

	@Test
	void rejectsPartialAlpha() {
		assertThrows(IllegalArgumentException.class, () -> new DynamicArmorDisplayTextureSpec(
				List.of("FFFFFF80"), List.of("0".repeat(64))));
	}

	@Test
	void stateSheetsAreChosenByTheFirstNonZeroHeldState() {
		DynamicArmorDisplayTextureSpec base = sheet("A0C0E0FF");
		DynamicArmorDisplayTextureSpec open = sheet("FF0000FF");
		DynamicArmorDisplayTextureSpec lit = sheet("00FF00FF");
		DynamicArmorDisplayTextureSpec visor = base.withState("open", open).withState("lit", lit);

		assertEquals(2, visor.states().size());
		assertEquals(64, visor.states().getFirst().hash().length());
		assertNull(visor.active(null));
		assertNull(visor.active(new DynamicHeldState(java.util.Map.of("open", 0F))));
		assertEquals(lit, visor.active(new DynamicHeldState(java.util.Map.of("lit", 1F))).sheet());
		assertEquals(open, visor.active(new DynamicHeldState(java.util.Map.of("lit", 1F, "open", 0.5F))).sheet());
		assertNull(base.active(new DynamicHeldState(java.util.Map.of("open", 1F))));
	}

	@Test
	void rejectsBadStateSheets() {
		DynamicArmorDisplayTextureSpec base = sheet("A0C0E0FF");
		assertThrows(IllegalArgumentException.class, () -> base.withState("Open", sheet("FF0000FF")));
		assertThrows(IllegalArgumentException.class,
				() -> base.withState("open", sheet("FF0000FF")).withState("open", sheet("00FF00FF")));
		assertThrows(IllegalArgumentException.class,
				() -> base.withState("open", base.withState("lit", sheet("00FF00FF"))));
		DynamicArmorDisplayTextureSpec many = base;
		for (int index = 0; index < DynamicArmorDisplayTextureSpec.MAX_STATES; index++) {
			many = many.withState("s" + index, sheet("FF0000FF"));
		}
		DynamicArmorDisplayTextureSpec full = many;
		assertThrows(IllegalArgumentException.class, () -> full.withState("extra", sheet("FF0000FF")));
	}

	private static DynamicArmorDisplayTextureSpec sheet(String color) {
		return new DynamicArmorDisplayTextureSpec(List.of("00000000", color),
				java.util.stream.IntStream.range(0, 32).mapToObj(y -> "1".repeat(32) + "0".repeat(32)).toList());
	}
}
