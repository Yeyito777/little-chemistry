package com.yeyito.littlechemistry.screenfx;

import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.ai.preview.ScreenFxPreview;
import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Carried light switched and scaled by the item's held state (or an entity's state key). */
class StateLightTest {
	private static final DynamicLightSpec GREATPICK = DynamicLightSpec.of(14, 0xFFB040)
			.withWhen(DynamicLightSpec.When.HELD, DynamicLightSpec.When.DROPPED).whileState("heat").dimColor(0xC02800);

	@Test
	void levelAndColourFollowTheState() {
		assertEquals(0, GREATPICK.levelAt(0));
		assertNull(GREATPICK.at(0), "state 0 is dark");
		assertNull(GREATPICK.at(-3));
		assertEquals(4, GREATPICK.levelAt(0.3));
		assertEquals(14, GREATPICK.levelAt(1));
		assertEquals(14, GREATPICK.levelAt(7), "values above 1 clamp");
		assertEquals(1, GREATPICK.levelAt(0.01), "any positive value gives some light");
		assertEquals(0xC02800, GREATPICK.colorAt(0));
		assertEquals(0xFFB040, GREATPICK.colorAt(1));
		int mid = GREATPICK.colorAt(0.5);
		assertTrue((mid >> 16 & 0xFF) > 0xC0 && (mid >> 16 & 0xFF) < 0xFF);
		DynamicLightSpec lit = GREATPICK.at(1);
		assertEquals(14, lit.level());
		assertEquals(0xFFB040, lit.color());
		assertFalse(lit.stateDriven());
		assertTrue(lit.shines(DynamicLightSpec.When.DROPPED) && !lit.shines(DynamicLightSpec.When.WORN));
	}

	@Test
	void plainLightIgnoresState() {
		DynamicLightSpec plain = DynamicLightSpec.of(12, 0xFF9040);
		assertSame(plain, plain.at(0));
		assertEquals(12, plain.levelAt(0));
		assertEquals(0xFF9040, plain.colorAt(0));
		DynamicLightSpec undimmed = plain.whileState("lit");
		assertEquals(0xFF9040, undimmed.colorAt(0.2), "without dimColor the colour stays");
	}

	@Test
	void stateSurvivesTheCatalogJsonAndOldEntriesStillDecode() {
		DynamicFxSpec fx = DynamicFxSpec.light(GREATPICK);
		String json = DynamicFxJson.encode(fx).toString();
		assertTrue(json.contains("\"state\":\"heat\"") && json.contains("\"dimColor\":\"C02800\""), json);
		assertEquals(GREATPICK, DynamicFxJson.decode(JsonParser.parseString(json).getAsJsonObject()).light());
		DynamicLightSpec old = DynamicFxJson.decode(JsonParser.parseString(
				"{\"light\":{\"level\":9,\"color\":\"40FF60\",\"when\":[\"held\"]}}").getAsJsonObject()).light();
		assertFalse(old.stateDriven());
		assertEquals(DynamicLightSpec.NO_DIM_COLOR, old.dimColor());
		assertFalse(DynamicFxJson.encode(DynamicFxSpec.light(old)).toString().contains("state"));
	}

	@Test
	void badKeysAndStrayDimColourAreRejected() {
		assertThrows(IllegalArgumentException.class, () -> DynamicLightSpec.of(9).whileState("Heat"));
		assertThrows(IllegalArgumentException.class, () -> DynamicLightSpec.of(9).whileState("state.heat"));
		assertThrows(IllegalArgumentException.class, () -> DynamicLightSpec.of(9).dimColor(0x200000));
		assertThrows(IllegalArgumentException.class, () -> DynamicLightSpec.of(9).whileState("lit").dimColor(0xFF000000));
		DynamicLightSpec entity = new DynamicLightSpec(8, 0xFFFFFF, Set.of(DynamicLightSpec.When.SELF)).whileState("glowing");
		assertDoesNotThrow(() -> DynamicFxSpec.light(entity).validateFor(DynamicContentType.ENTITY, false));
	}

	@Test
	void verifyNeedsBehaviorToNameTheState() {
		DynamicFxSpec fx = DynamicFxSpec.light(GREATPICK);
		IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
				() -> ScreenFxVerification.validate(fx, "class B { void mine() {} }"));
		assertTrue(missing.getMessage().contains("heat"), missing.getMessage());
		assertDoesNotThrow(() -> ScreenFxVerification.validate(fx,
				"class B { void mine(ItemStack s) { DynamicHeldState.set(s, \"heat\", 1); } }"));
		assertDoesNotThrow(() -> ScreenFxVerification.validate(DynamicFxSpec.light(DynamicLightSpec.of(9)), ""));
	}

	@Test
	void previewDrawsEachStateValue() {
		int plain = ScreenFxPreview.light(DynamicLightSpec.of(14, 0xFFB040)).width();
		int stated = ScreenFxPreview.light(GREATPICK).width();
		assertTrue(stated > plain * 3 / 2, "full, faint and dark cells beside the torch");
	}
}
