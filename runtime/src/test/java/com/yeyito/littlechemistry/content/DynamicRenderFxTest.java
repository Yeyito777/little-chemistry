package com.yeyito.littlechemistry.content;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicRenderFxTest {
	private static final int RED = 0xFFFF0000;
	private static final int CYAN = 0xFF00FFFF;

	@Test
	void glowLayerTargetsTheBaseHashAndRejectsMismatchedOrEmptyLayers() {
		DynamicTextureSpec base = solid(8, 8, RED);
		DynamicGlowLayer glow = DynamicGlowLayer.over(base, dot(8, 8, CYAN));
		assertEquals(DynamicGlowLayer.hash(base), glow.target());
		assertEquals("1", glow.intensity());
		assertTrue(glow.constant());
		assertThrows(IllegalArgumentException.class, () -> DynamicGlowLayer.over(base, dot(16, 16, CYAN)));
		assertThrows(IllegalArgumentException.class, () -> DynamicGlowLayer.over(base, solid(8, 8, 0)));
	}

	@Test
	void pulsingAndStateGatedIntensityEvaluate() {
		DynamicGlowLayer glow = DynamicGlowLayer.over(solid(4, 4, RED), dot(4, 4, CYAN)).pulsing(2.0, 0.25)
				.whenState("charged");
		assertEquals(Set.of("charged"), glow.stateNames());
		assertFalse(glow.constant());
		var expression = DynamicGlowLayer.parse(glow.intensity(), glow.stateNames());
		double min = 1;
		double max = 0;
		for (int step = 0; step < 200; step++) {
			double value = expression.evaluate(new double[] {step / 100.0, 0.5, 0, 1});
			min = Math.min(min, value);
			max = Math.max(max, value);
			assertEquals(0, expression.evaluate(new double[] {step / 100.0, 0.5, 0, 0}), 1e-9, "state off is dark");
		}
		assertEquals(0.25, min, 0.01);
		assertEquals(1.0, max, 0.01);
	}

	@Test
	void intensityRejectsUnknownSourcesAndTooManyStates() {
		DynamicGlowLayer glow = DynamicGlowLayer.over(solid(4, 4, RED), dot(4, 4, CYAN));
		assertThrows(IllegalArgumentException.class, () -> glow.withIntensity("walk * 2"));
		StringBuilder many = new StringBuilder("0");
		for (int index = 0; index <= DynamicGlowLayer.MAX_STATES; index++) many.append(" + state.s").append(index);
		assertThrows(IllegalArgumentException.class, () -> glow.withIntensity(many.toString()));
		assertEquals("clamp(1 - abs(day_time - 0.5) * 4, 0, 1)",
				glow.withIntensity("clamp(1 - abs(day_time - 0.5) * 4, 0, 1)").intensity());
	}

	@Test
	void animationSamplesFramesWithTimesAndInterpolation() {
		DynamicTextureSpec base = solid(4, 4, RED);
		DynamicTextureAnimation animation = DynamicTextureAnimation.of(base,
				List.of(base, solid(4, 4, CYAN), solid(4, 4, 0xFF00FF00)), 4);
		assertEquals(12, animation.cycleTicks());
		assertArrayEquals(new double[] {0, 1, 0}, animation.sample(0), 1e-9);
		assertArrayEquals(new double[] {1, 2, 0}, animation.sample(5), 1e-9);
		assertArrayEquals(new double[] {2, 0, 0}, animation.sample(11.5), 1e-9);
		assertArrayEquals(new double[] {0, 1, 0}, animation.sample(12), 1e-9);
		assertArrayEquals(new double[] {2, 0, 0}, animation.sample(-1), 1e-9);

		DynamicTextureAnimation timed = animation.withFrameTimes(List.of(10, 2, 2)).withInterpolation(true);
		assertEquals(14, timed.cycleTicks());
		assertArrayEquals(new double[] {0, 1, 0.5}, timed.sample(5), 1e-9);
		assertArrayEquals(new double[] {1, 2, 0.5}, timed.sample(11), 1e-9);
		assertThrows(IllegalArgumentException.class, () -> animation.withFrameTimes(List.of(1, 2)));
		assertThrows(IllegalArgumentException.class, () -> DynamicTextureAnimation.of(base, List.of(base), 4));
		assertThrows(IllegalArgumentException.class, () -> DynamicTextureAnimation.of(base,
				List.of(base, solid(8, 8, RED)), 4));
		assertThrows(IllegalArgumentException.class, () -> DynamicTextureAnimation.of(base, List.of(base, base), 0));
	}

	@Test
	void stripSplitsTopToBottom() {
		int[] pixels = new int[4 * 12];
		Arrays.fill(pixels, 0, 16, RED);
		Arrays.fill(pixels, 16, 32, CYAN);
		Arrays.fill(pixels, 32, 48, 0xFF00FF00);
		DynamicTextureSpec strip = DynamicTextureSpec.fromArgb(4, 12, pixels);
		List<DynamicTextureSpec> frames = DynamicTextureAnimation.split(strip, 4, 4);
		assertEquals(3, frames.size());
		assertEquals(CYAN, frames.get(1).argb()[0]);
		DynamicTextureAnimation animation = DynamicTextureAnimation.strip(solid(4, 4, RED), strip, 3);
		assertEquals(3, animation.frames().size());
		assertThrows(IllegalArgumentException.class, () -> DynamicTextureAnimation.split(strip, 4, 5));
	}

	@Test
	void beamStylesValidateRangesWithClearMessages() {
		DynamicBeamStyle arc = DynamicBeamStyle.arc("zap", 0xFF9FE8FF, 0.12F).withDuration(8);
		assertEquals(DynamicBeamKind.ARC, arc.kind());
		assertEquals(8, arc.durationTicks());
		assertTrue(arc.glow());
		DynamicBeamStyle rope = DynamicBeamStyle.rope("leash", 0xFF6B4A2B, 0.06F);
		assertFalse(rope.glow());
		DynamicBeamStyle trail = DynamicBeamStyle.trail("slash", 0xE0FFFFFF, 0.6F, DynamicTrailTrigger.SWING);
		assertEquals(DynamicTrailTrigger.SWING, trail.trigger());
		var bad = assertThrows(IllegalArgumentException.class, () -> DynamicBeamStyle.beam("Bad Id", RED, 0.1F));
		assertTrue(bad.getMessage().contains("Bad Id"), bad.getMessage());
		assertThrows(IllegalArgumentException.class, () -> DynamicBeamStyle.beam("wide", RED, 50F));
		assertThrows(IllegalArgumentException.class, () -> DynamicBeamStyle.beam("long", RED, 0.1F).withDuration(1_000_000));
		assertThrows(IllegalArgumentException.class, () -> DynamicBeamStyle.beam("tex", RED, 0.1F)
				.withTexture(solid(128, 4, RED)));
	}

	@Test
	void renderFxRejectsDuplicatesAndUnknownTargets() {
		DynamicTextureSpec base = solid(8, 8, RED);
		DynamicGlowLayer glow = DynamicGlowLayer.over(base, dot(8, 8, CYAN));
		DynamicBeamStyle zap = DynamicBeamStyle.arc("zap", CYAN, 0.1F);
		assertThrows(IllegalArgumentException.class, () -> DynamicRenderFx.of(List.of(glow, glow), List.of(), List.of()));
		assertThrows(IllegalArgumentException.class, () -> DynamicRenderFx.of(List.of(), List.of(), List.of(zap, zap)));
		DynamicRenderFx fx = DynamicRenderFx.glows(glow).withBeam(zap)
				.withAnimation(DynamicTextureAnimation.of(glow, List.of(glow.texture(), dot(8, 8, RED)), 2));
		assertSame(zap, fx.beam("zap"));
		assertNull(fx.beam("missing"));
		assertSame(glow, fx.glow(glow.target()));
		assertTrue(fx.animatesOverTime());

		fx.validateTargets(Map.of(glow.target(), new int[] {8, 8}), "item");
		var missing = assertThrows(IllegalArgumentException.class, () -> fx.validateTargets(Map.of(), "item"));
		assertTrue(missing.getMessage().contains("item"), missing.getMessage());
		assertThrows(IllegalArgumentException.class, () -> fx.validateTargets(Map.of(glow.target(), new int[] {16, 16}),
				"item"));
	}

	@Test
	void jsonRoundTripsEveryField() {
		DynamicTextureSpec base = solid(8, 8, RED);
		DynamicGlowLayer glow = DynamicGlowLayer.over(base, dot(8, 8, CYAN)).pulsing(1.5, 0.3).whenState("lit");
		DynamicRenderFx fx = DynamicRenderFx.of(List.of(glow),
				List.of(DynamicTextureAnimation.of(base, List.of(base, solid(8, 8, CYAN)), 5)
						.withFrameTimes(List.of(5, 9)).withInterpolation(true)),
				List.of(DynamicBeamStyle.beam("laser", 0xC0FF2020, 0.2F).withColors(0xC0FF2020, 0x00FF8080)
								.withWidths(0.2F, 0.05F).withWobble(0.1F, 3F).withScroll(2F).withTexture(solid(16, 4, CYAN)),
						DynamicBeamStyle.rope("vine", 0xFF2E7D32, 0.08F).withSag(0.7F).withSegments(20).withGlow(false),
						DynamicBeamStyle.trail("comet", 0xFFFFE080, 0.3F, DynamicTrailTrigger.MOVING).withTrailTicks(14)
								.withFade(3)));
		DynamicRenderFx decoded = DynamicRenderFxJson.decode(DynamicRenderFxJson.encode(fx));
		assertEquals(fx, decoded);
		assertEquals(DynamicRenderFx.NONE, DynamicRenderFxJson.decode(DynamicRenderFxJson.encode(DynamicRenderFx.NONE)));
	}

	static DynamicTextureSpec solid(int width, int height, int argb) {
		int[] pixels = new int[width * height];
		Arrays.fill(pixels, argb);
		return DynamicTextureSpec.fromArgb(width, height, pixels);
	}

	static DynamicTextureSpec dot(int width, int height, int argb) {
		int[] pixels = new int[width * height];
		pixels[width + 1] = argb;
		pixels[width + 2] = argb;
		return DynamicTextureSpec.fromArgb(width, height, pixels);
	}
}
