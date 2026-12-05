package com.yeyito.littlechemistry.screenfx;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenFxMixerTest {
	private static final DynamicScreenEffect BLAST = DynamicScreenEffect.of("blast").envelope(0.1F, 0.5F, 1.0F)
			.shake(1, 20).flash(0xFFFFFF, 0.8F).fov(1.2F).blur(6).roll(10);

	@Test
	void playedEnvelopeRisesHoldsFallsAndEnds() {
		assertEquals(0, ScreenFxMixer.played(BLAST, 0), 1e-6);
		assertEquals(0.5F, ScreenFxMixer.played(BLAST, 0.05F), 1e-3);
		assertEquals(1, ScreenFxMixer.played(BLAST, 0.3F), 1e-6);
		assertEquals(0.5F, ScreenFxMixer.played(BLAST, 1.1F), 1e-3);
		assertTrue(ScreenFxMixer.played(BLAST, 1.61F) < 0);
	}

	@Test
	void sustainedLevelFollowsTheState() {
		DynamicScreenEffect held = DynamicScreenEffect.of("glow").whileHeld().envelope(0.5F, 0, 1).tint(0x40FF0000);
		float level = 0;
		for (int tick = 0; tick < 5; tick++) level = ScreenFxMixer.sustained(held, level, true, 0.05F);
		assertEquals(0.5F, level, 1e-4);
		level = ScreenFxMixer.sustained(held, level, false, 0.25F);
		assertEquals(0.25F, level, 1e-4);
	}

	@Test
	void stackingIsCappedAndAccessibilityScales() {
		List<ScreenFxMixer.Layer> layers = List.of(new ScreenFxMixer.Layer("a", BLAST, 1, 1),
				new ScreenFxMixer.Layer("a", BLAST, 1, 2), new ScreenFxMixer.Layer("a", BLAST, 1, 3));
		ScreenFxMixer.Frame full = ScreenFxMixer.mix(layers, 0.37, 1, 1);
		assertTrue(Math.abs(full.shakePitch()) <= ScreenFxMixer.SHAKE_PITCH_DEGREES + 1e-4);
		assertTrue(full.roll() <= DynamicScreenEffect.MAX_ROLL + ScreenFxMixer.SHAKE_ROLL_DEGREES + 1e-4);
		assertEquals(DynamicScreenEffect.MAX_FOV, full.fovScale(), 1e-4);
		assertEquals(6, full.blur(), 1e-4);
		assertEquals(3, full.tints().size());
		ScreenFxMixer.Frame still = ScreenFxMixer.mix(layers, 0.37, 0, 0);
		assertFalse(still.moves());
		assertEquals(1, still.fovScale(), 1e-6);
		assertEquals(0, still.blur(), 1e-6);
		assertEquals(3, still.tints().size(), "flashes are capped, not removed, by the motion setting");
		assertEquals(ScreenFxMixer.Frame.NEUTRAL, ScreenFxMixer.mix(List.of(), 0, 1, 1));
	}

	@Test
	void flashLimiterDimsTheFourthFlashInASecond() {
		ScreenFxMixer.FlashLimiter limiter = new ScreenFxMixer.FlashLimiter();
		assertEquals(1, limiter.admit(10.0));
		assertEquals(1, limiter.admit(10.2));
		assertEquals(1, limiter.admit(10.4));
		assertEquals(ScreenFxMixer.LIMITED_FLASH_SCALE, limiter.admit(10.6));
		assertEquals(1, limiter.admit(11.3));
		assertTrue(ScreenFxMixer.isFlash(BLAST));
		assertFalse(ScreenFxMixer.isFlash(DynamicScreenEffect.of("slow").envelope(1, 1, 1).flash(0xFFFFFF, 0.8F)));
	}

	@Test
	void fogOnlyComesNearer() {
		ScreenFxMixer.Fog fog = new ScreenFxMixer.Fog(0x808080, 2, 20, 0.5F);
		assertEquals(90, ScreenFxMixer.fogEnd(160, fog), 1e-4);
		assertEquals(8, ScreenFxMixer.fogEnd(8, fog), 1e-4);
		assertEquals(0x404040, ScreenFxMixer.blendRgb(0x000000, 0x808080, 0.5F));
	}

	@Test
	void pulseBreathesWithinItsDepth() {
		DynamicScreenEffect pulsing = DynamicScreenEffect.of("p").pulse(1, 0.4F).tint(0x40FF0000);
		assertEquals(1, ScreenFxMixer.pulse(pulsing, 0), 1e-5);
		assertEquals(0.6F, ScreenFxMixer.pulse(pulsing, 0.5), 1e-5);
	}
}
