package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicFxSpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicTextureSpec icon() {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) rows.add("0".repeat(8) + "1".repeat(8));
		return new DynamicTextureSpec(List.of("00000000", "A0A0A0FF"), rows);
	}

	/** A 64x36 visor: green frame at the edges, translucent green glass in the middle. */
	static DynamicTextureSpec visor() {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 36; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 64; x++) row.append(x < 6 || x > 57 || y < 4 || y > 31 ? '1' : '2');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", "103010FF", "20FF4040"), rows);
	}

	static DynamicFxSpec goggles() {
		return goggles(DynamicFxTrigger.of(DynamicFxTrigger.Kind.WORN));
	}

	static DynamicFxSpec goggles(DynamicFxTrigger nightTrigger) {
		return DynamicFxSpec.light(DynamicLightSpec.of(9, 0x40FF60))
				.withOverlay(new DynamicFxOverlay("visor", visor()))
				.withEffect(DynamicScreenEffect.of("night").whileState(nightTrigger).envelope(0.4F, 0, 0.4F)
						.overlay("visor", 0.9F).grade(0.3F, 1.2F, 0.2F).tint(0x3020FF40).pulse(0.5F, 0.2F))
				.withEffect(DynamicScreenEffect.of("glare").envelope(0.02F, 0.1F, 0.8F).flash(0xFFFFFF, 0.8F)
						.shake(0.5F, 14).fov(1.1F).blur(4).distortion(0.4F, 2).aberration(0.6F).roll(5)
						.vignette(0x000000, 0.7F).fog(0x203020, 2, 24));
	}

	static DynamicContentDefinition item(String name, DynamicContentType type, DynamicFxSpec fx) {
		return new DynamicContentDefinition(type, name, "Thing", "A thing.", DynamicRarity.COMMON, 0L, "0".repeat(64),
				icon(), null, null, null, DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null, null, null, List.of(), null, null, null, null, null, null, null, fx);
	}

	@Test
	void catalogRoundTripKeepsEveryField() {
		DynamicFxSpec spec = goggles(DynamicFxTrigger.of(DynamicFxTrigger.Kind.HELD)).withLight(DynamicLightSpec.of(9, 0x40FF60).withWhen(DynamicLightSpec.When.HELD,
				DynamicLightSpec.When.DROPPED));
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(item("lamp", DynamicContentType.ITEM,
				spec.withEffect(DynamicScreenEffect.of("dizzy").whileEffect("minecraft:nausea").roll(-8)))));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(DynamicContentJson.CURRENT_FORMAT, decoded.format());
		DynamicFxSpec back = decoded.definitions().getFirst().fx();
		assertEquals(spec.light(), back.light());
		assertEquals(3, back.effects().size());
		assertEquals(spec.effect("night"), back.effect("night"));
		assertEquals(spec.effect("glare"), back.effect("glare"));
		assertEquals(DynamicFxTrigger.effect("minecraft:nausea"), back.effect("dizzy").trigger());
		assertArrayEquals(spec.overlay("visor").texture().argb(), back.overlay("visor").texture().argb());
	}

	@Test
	void definitionsWithoutFxDecodeToNone() {
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1,
				List.of(item("plain", DynamicContentType.ITEM, null)));
		assertTrue(DynamicContentJson.decode(encoded).definitions().getFirst().fx().isEmpty());
		assertTrue(!new String(encoded).contains("\"fx\""));
	}

	@Test
	void rangesAndReferencesAreChecked() {
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").shake(1.5F, 10));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").shake(0.5F, 60));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").fov(2));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").tint(0xFFFFFFFF));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").pulse(10, 1));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").roll(90));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("Bad Id"));
		assertThrows(IllegalArgumentException.class, () -> DynamicScreenEffect.of("x").envelope(0, 0, 0).roll(3)
				.whileState(DynamicFxTrigger.PLAYED).shake(0.1F, 5).envelope(0, 0, 0));
		assertEquals(0.8F, (DynamicScreenEffect.of("x").flash(0xFFFFFF, 1).tint() >>> 24) / 255F, 0.06F);
		assertThrows(IllegalArgumentException.class, () -> DynamicFxSpec.effects(DynamicScreenEffect.of("blank")));
		assertThrows(IllegalArgumentException.class, () -> DynamicFxSpec.effects(
				DynamicScreenEffect.of("v").overlay("missing", 1)));
		assertThrows(IllegalArgumentException.class, () -> DynamicFxSpec.effects(
				DynamicScreenEffect.of("a").roll(2), DynamicScreenEffect.of("a").roll(3)));
		assertThrows(IllegalArgumentException.class, () -> new DynamicLightSpec(16, 0xFFFFFF, Set.of(DynamicLightSpec.When.HELD)));
		assertThrows(IllegalArgumentException.class, () -> new DynamicLightSpec(5, 0xFFFFFF, Set.of()));
		assertThrows(IllegalArgumentException.class, () -> DynamicTriggerCheck.overlayTooSmall());
	}

	@Test
	void triggersAndLightMustFitTheContentKind() {
		// whileWorn needs armor, whileInFluid a bucket, SELF light an entity.
		assertThrows(IllegalArgumentException.class, () -> item("lamp", DynamicContentType.ITEM, goggles()));
		assertThrows(IllegalArgumentException.class, () -> item("lamp", DynamicContentType.ITEM,
				DynamicFxSpec.effects(DynamicScreenEffect.of("wet").whileInFluid().blur(2))));
		assertThrows(IllegalArgumentException.class, () -> item("lamp", DynamicContentType.ITEM,
				DynamicFxSpec.light(new DynamicLightSpec(8, 0xFFFFFF, Set.of(DynamicLightSpec.When.SELF)))));
		goggles().validateFor(DynamicContentType.ARMOR, false);
		DynamicFxSpec.light(new DynamicLightSpec(8, 0xFFFFFF, Set.of(DynamicLightSpec.When.SELF)))
				.validateFor(DynamicContentType.ENTITY, false);
		assertThrows(IllegalArgumentException.class, () -> DynamicFxSpec.light(DynamicLightSpec.of(8))
				.validateFor(DynamicContentType.ENTITY, false));
		assertThrows(IllegalArgumentException.class, () -> DynamicFxSpec.effects(DynamicScreenEffect.of("h")
				.whileHeld().roll(3)).validateFor(DynamicContentType.ENTITY, false));
	}

	private static final class DynamicTriggerCheck {
		static void overlayTooSmall() {
			new DynamicFxOverlay("tiny", icon().rows().size() == 16
					? new DynamicTextureSpec(List.of("FFFFFFFF"), List.of("0".repeat(8))) : icon());
		}
	}
}
