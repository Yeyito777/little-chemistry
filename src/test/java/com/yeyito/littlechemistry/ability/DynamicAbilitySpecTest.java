package com.yeyito.littlechemistry.ability;

import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.ai.preview.AbilityHudPreview;
import com.yeyito.littlechemistry.ai.preview.PreviewImage;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DynamicAbilitySpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicTextureSpec icon(String color) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < 16; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < 16; x++) row.append(Math.abs(x - 7.5) + Math.abs(y - 7.5) < 7 ? '1' : '0');
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(List.of("00000000", color), rows);
	}

	static DynamicAbilitySpec staff() {
		return DynamicAbilitySpec.create()
				.ability(DynamicAbility.of("fireball", "Fireball").withKey(1).withUse().withCooldown(40).withCost("mana", 25))
				.ability(DynamicAbility.of("blink", "Blink").withKey(2).withCooldown(100).withCost("mana", 40)
						.withIcon(icon("80C0FFFF")))
				.meter(DynamicMeter.of("mana", "Mana", 0, 100).withInitial(100).withRegen(5).withRegenDelay(40))
				.hud(DynamicHudElement.bar("meter:mana").withColor(0xFF3A7BFF).withLabel("Mana {meter:mana}/{meter_max:mana}")
						.withIcon(icon("3A7BFFFF")).withSegments(4))
				.hud(DynamicHudElement.gauge("meter:mana").at(DynamicHudAnchor.BOTTOM_RIGHT, 0, 0).withColor(0xFFFF8030)
						.withLabel("Heat"))
				.hud(DynamicHudElement.compass("spawn").at(DynamicHudAnchor.TOP_RIGHT, 0, 0).withLabel("Home"))
				.hud(DynamicHudElement.compass("north").at(DynamicHudAnchor.TOP, 0, 0).withSize(120, 12))
				.hud(DynamicHudElement.radar(24, "hostile,passive").at(DynamicHudAnchor.TOP_LEFT, 0, 0))
				.hud(DynamicHudElement.timer("cooldown:blink").at(DynamicHudAnchor.CROSSHAIR, 0, 0).withLabel("Blink"))
				.hud(DynamicHudElement.text("Charge {value:charge|1}").at(DynamicHudAnchor.LEFT, 0, 0))
				.validate();
	}

	static DynamicContentDefinition item(String name, DynamicAbilitySpec spec) {
		return new DynamicContentDefinition(DynamicContentType.ITEM, name, "Staff", "A staff.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), icon("C04040FF"), null, null,
				null, DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null,
				com.yeyito.littlechemistry.content.DynamicItemComponents.NONE, null, List.of(), null, spec);
	}

	@Test
	void catalogRoundTripKeepsEverything() {
		DynamicAbilitySpec spec = staff();
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(item("mana_staff", spec)));
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(encoded);
		assertEquals(DynamicContentJson.CURRENT_FORMAT, decoded.format());
		assertEquals(spec, decoded.definitions().getFirst().abilities());
	}

	@Test
	void definitionsWithoutAbilitiesStayNull() {
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(item("plain", null)));
		assertNull(DynamicContentJson.decode(encoded).definitions().getFirst().abilities());
		assertNull(item("empty", DynamicAbilitySpec.create()).abilities());
	}

	@Test
	void undeclaredMetersAndBadBindingsAreReportedTogether() throws Exception {
		var outcome = ValidationProblems.collect(() -> DynamicAbilitySpec.create()
				.ability(DynamicAbility.of("zap", "Zap").withKey(7).withCost("mana", 5))
				.hud(DynamicHudElement.bar("meterz:mana"))
				.hud(DynamicHudElement.timer("cooldown:missing"))
				.hud(DynamicHudElement.compass("nowhere"))
				.validate());
		String problems = String.join("\n", outcome.problems());
		assertTrue(problems.contains("key must be 0"), problems);
		assertTrue(problems.contains("Meter 'mana' is used but not declared"), problems);
		assertTrue(problems.contains("unknown source"), problems);
		assertTrue(problems.contains("cooldown:missing"), problems);
		assertTrue(problems.contains("Compass target"), problems);
	}

	@Test
	void onlyItemsTriggerOnUse() {
		DynamicAbilitySpec spec = DynamicAbilitySpec.create().ability(DynamicAbility.of("zap", "Zap").withUse());
		assertThrows(IllegalArgumentException.class, () -> new DynamicContentDefinition(DynamicContentType.BLOCK,
				"block", "Block", "", DynamicRarity.COMMON, 0L, "0".repeat(64), icon("FFFFFFFF"), null, null,
				null, null, null, DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null,
				DynamicItemVisuals.NONE, null, null, null,
				com.yeyito.littlechemistry.content.DynamicItemComponents.NONE, null, List.of(), null, spec));
	}

	@Test
	void regenerationPausesAfterSpendingThenRefills() {
		DynamicMeter mana = DynamicMeter.of("mana", "Mana", 0, 100).withInitial(100).withRegen(20).withRegenDelay(10);
		AbilityIndex.MeterEntry entry = new AbilityIndex.MeterEntry("staff:mana", null, mana);
		AbilityPlayerState state = new AbilityPlayerState();
		assertEquals(100, state.meter("staff:mana", mana));
		state.setMeter("staff:mana", mana, 50, 0);
		for (long tick = 1; tick <= 9; tick++) state.regenerate(List.of(entry), tick);
		assertEquals(50, state.meter("staff:mana", mana), 1.0E-9, "paused for 10 ticks");
		for (long tick = 10; tick <= 19; tick++) state.regenerate(List.of(entry), tick);
		assertEquals(60, state.meter("staff:mana", mana), 1.0E-9, "1 per tick after the pause");
		for (long tick = 21; tick <= 200; tick++) state.regenerate(List.of(entry), tick);
		assertEquals(100, state.meter("staff:mana", mana), 1.0E-9, "clamped at max");

		DynamicMeter heat = DynamicMeter.of("heat", "Heat", 0, 100).withRegen(-10);
		AbilityIndex.MeterEntry heatEntry = new AbilityIndex.MeterEntry("armor:heat", null, heat);
		state.setMeter("armor:heat", heat, 30, 0);
		for (long tick = 1; tick <= 100; tick++) state.regenerate(List.of(heatEntry), tick);
		assertEquals(0, state.meter("armor:heat", heat), 1.0E-9, "heat cools to min");
	}

	@Test
	void savedStateKeepsTimeLeftAcrossClocks() {
		AbilityPlayerState state = new AbilityPlayerState();
		DynamicMeter mana = DynamicMeter.of("mana", "Mana", 0, 100);
		state.setMeter("staff:mana", mana, 42, 1000);
		state.setCooldown("staff:fireball", 40, 1000);
		state.grant("food:breath", 0, 1000);
		state.grant("food:dash", 200, 1000);
		state.setTimer("staff:charge", 60, 1000);
		state.setValue("staff:x", 12.5);
		state.setText("staff:mode", "fire");
		long[] clock = {1010};
		var codec = AbilityPlayerState.codec(() -> clock[0]);
		var json = codec.encodeStart(JsonOps.INSTANCE, state).getOrThrow();
		clock[0] = 5;
		AbilityPlayerState loaded = codec.parse(JsonOps.INSTANCE, json).getOrThrow();
		assertEquals(42, loaded.meter("staff:mana", mana));
		assertEquals(30, loaded.cooldownRemaining("staff:fireball", 5));
		assertEquals(40, loaded.cooldownTotal("staff:fireball"));
		assertEquals(-1, loaded.grantRemaining("food:breath", 5));
		assertEquals(190, loaded.grantRemaining("food:dash", 5));
		assertEquals(50, loaded.timerRemaining("staff:charge", 5));
		assertEquals(12.5, loaded.value("staff:x"));
		assertEquals("fire", loaded.text("staff:mode"));
	}

	@Test
	void pruneDropsDeletedContent() {
		AbilityPlayerState state = new AbilityPlayerState();
		state.setValue("gone:x", 1);
		state.setValue("kept:x", 2);
		state.prune(name -> name.equals("kept"));
		assertFalse(state.hasValue("gone:x"));
		assertTrue(state.hasValue("kept:x"));
	}

	@Test
	void placeholdersExpandWithFormats() {
		assertEquals(3, HudBinding.placeholders("Mana {meter:mana}/{meter_max:mana} {value:x|2}").size());
		assertEquals("7", HudBinding.format(7.0, -1));
		assertEquals("2.5", HudBinding.format(2.5, -1));
		assertEquals("12", HudBinding.format(12.4, -1));
		assertEquals("1.50", HudBinding.format(1.5, 2));
	}

	@Test
	void sweepSpansCoverTheRightShare() {
		short[] full = HudPainter.computeSpans(16, 0, 0, 360, true);
		short[] half = HudPainter.computeSpans(16, 0, 0, 180, true);
		assertEquals(256, covered(full));
		int halfCovered = covered(half);
		assertTrue(halfCovered >= 120 && halfCovered <= 136, "half sweep covers about half: " + halfCovered);
		int disc = covered(HudPainter.computeSpans(32, 0, 0, 360, false));
		assertTrue(Math.abs(disc - Math.PI * 256) < 40, "disc area " + disc);
	}

	private static int covered(short[] runs) {
		int pixels = 0;
		for (int i = 0; i < runs.length; i += 3) pixels += runs[i + 2] - runs[i + 1];
		return pixels;
	}

	@Test
	void previewDrawsEveryPiece() throws Exception {
		PreviewImage sheet = AbilityHudPreview.sheet(staff(), icon("C04040FF"));
		assertEquals(AbilityHudPreview.GUI_WIDTH * AbilityHudPreview.SCALE, sheet.width());
		Path out = Path.of("build/test-previews/hud.png");
		sheet.writePng(out);
		// The mana bar's fill colour appears.
		boolean blue = false;
		for (int pixel : sheet.pixels()) if ((pixel & 0xFFFFFF) == 0x3A7BFF) blue = true;
		assertTrue(blue);
	}
}
