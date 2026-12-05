package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenFxVerificationTest {
	private static final DynamicFxSpec GRENADE = DynamicFxSpec.effects(
			DynamicScreenEffect.of("boom").envelope(0.02F, 0.1F, 1).shake(0.9F, 18).flash(0xFFFFFF, 0.8F),
			DynamicScreenEffect.of("held").whileHeld().vignette(0xFF0000, 0.3F));

	@Test
	void literalIdsAreParsedFromEveryCallForm() {
		String source = """
				public final class GeneratedBehaviorImpl {
				  void a(Object c) {
				    DynamicScreenFx.playAround(level, context.definition(), "boom", pos.x, f(1, 2), pos.z, 12);
				    com.yeyito.littlechemistry.screenfx.DynamicScreenFx.play(player, def, "boom", 0.5F);
				    DynamicScreenFx.play(player, "other_content", "theirs");
				    DynamicScreenFx.playLocal(live.name(), "boom", 1);
				    DynamicScreenFx.stop(player, def, ids[0]);
				  }
				}
				""";
		assertEquals(List.of("boom", "boom", "boom"), ScreenFxVerification.referencedEffectIds(source));
		assertDoesNotThrow(() -> ScreenFxVerification.validate(GRENADE, source));
	}

	@Test
	void undefinedOrStateIdsAndUncalledEffectsFail() {
		assertThrows(IllegalArgumentException.class, () -> ScreenFxVerification.validate(GRENADE,
				"class X { void f() { DynamicScreenFx.play(p, d, \"bang\"); } }"));
		IllegalArgumentException state = assertThrows(IllegalArgumentException.class, () -> ScreenFxVerification
				.validate(GRENADE, "class X { void f() { DynamicScreenFx.play(p, d, \"held\"); } }"));
		assertTrue(state.getMessage().contains("held"));
		IllegalArgumentException never = assertThrows(IllegalArgumentException.class,
				() -> ScreenFxVerification.validate(GRENADE, "class X {}"));
		assertTrue(never.getMessage().contains("never calls"));
		assertDoesNotThrow(() -> ScreenFxVerification.validate(DynamicFxSpec.effects(
				DynamicScreenEffect.of("held").whileHeld().vignette(0xFF0000, 0.3F)), "class X {}"));
	}

	@Test
	void blindingOrEmptyOverlaysFail() {
		DynamicTextureSpec solid = texture('1');
		DynamicTextureSpec clear = texture('0');
		assertThrows(IllegalArgumentException.class, () -> ScreenFxVerification.validate(
				new DynamicFxSpec(null, List.of(DynamicScreenEffect.of("v").whileHeld().overlay("o", 1)),
						List.of(new DynamicFxOverlay("o", solid))), ""));
		assertDoesNotThrow(() -> ScreenFxVerification.validate(
				new DynamicFxSpec(null, List.of(DynamicScreenEffect.of("v").whileHeld().overlay("o", 0.4F)),
						List.of(new DynamicFxOverlay("o", solid))), ""));
		assertThrows(IllegalArgumentException.class, () -> ScreenFxVerification.validate(
				new DynamicFxSpec(null, List.of(DynamicScreenEffect.of("v").whileHeld().overlay("o", 1)),
						List.of(new DynamicFxOverlay("o", clear))), ""));
		assertThrows(IllegalArgumentException.class, () -> ScreenFxVerification.validate(
				new DynamicFxSpec(null, List.of(DynamicScreenEffect.of("v").whileHeld().roll(3)),
						List.of(new DynamicFxOverlay("o", solid))), ""));
	}

	private static DynamicTextureSpec texture(char key) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 18; y++) rows.add(String.valueOf(key).repeat(32));
		return new DynamicTextureSpec(List.of("00000000", "202020FF"), rows);
	}
}
