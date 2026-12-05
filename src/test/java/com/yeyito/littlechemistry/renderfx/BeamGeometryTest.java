package com.yeyito.littlechemistry.renderfx;

import com.yeyito.littlechemistry.content.DynamicBeamStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeamGeometryTest {
	private static final double[] A = {1, 64, 1};
	private static final double[] B = {7, 66, -3};

	@Test
	void everyKindStartsAndEndsAtItsEndpoints() {
		for (DynamicBeamStyle style : List.of(DynamicBeamStyle.beam("laser", 0xFFFF0000, 0.2F).withWobble(0.5F, 4F),
				DynamicBeamStyle.arc("zap", 0xFF80E0FF, 0.1F), DynamicBeamStyle.rope("leash", 0xFF805030, 0.06F))) {
			for (double seconds : new double[] {0, 0.37, 5.2}) {
				BeamGeometry.Strand main = BeamGeometry.strands(style, A, B, seconds, 99).getFirst();
				double[] p = main.points();
				int last = p.length - 3;
				assertEquals(A[0], p[0], 1e-6, style.id());
				assertEquals(A[1], p[1], 1e-6, style.id());
				assertEquals(B[0], p[last], 1e-6, style.id());
				assertEquals(B[1], p[last + 1], 1e-6, style.id());
				assertEquals(B[2], p[last + 2], 1e-6, style.id());
				assertEquals(style.segments() + 1, main.size(), style.id());
			}
		}
	}

	@Test
	void arcsForkAndReForkOverTime() {
		DynamicBeamStyle zap = DynamicBeamStyle.arc("zap", 0xFF80E0FF, 0.1F);
		List<BeamGeometry.Strand> now = BeamGeometry.strands(zap, A, B, 0.0, 7);
		assertEquals(3, now.size(), "main bolt plus two branches");
		assertTrue(now.get(1).widthScale() < 1);
		double[] later = BeamGeometry.strands(zap, A, B, 0.5, 7).getFirst().points();
		assertNotEquals(now.getFirst().points()[9], later[9], "re-forked after half a second");
		double[] same = BeamGeometry.strands(zap, A, B, 0.01, 7).getFirst().points();
		assertEquals(now.getFirst().points()[9], same[9], 1e-12, "stable within one fork");
	}

	@Test
	void ropesSagBelowTheStraightLine() {
		DynamicBeamStyle rope = DynamicBeamStyle.rope("vine", 0xFF2E7D32, 0.08F).withSag(1.5F).withWobble(0, 0);
		double[] p = BeamGeometry.strands(rope, new double[] {0, 10, 0}, new double[] {8, 10, 0}, 0, 1).getFirst().points();
		int middle = p.length / 3 / 2;
		assertEquals(10 - 1.5, p[middle * 3 + 1], 1e-6);
	}

	@Test
	void fadeRampsInAndOut() {
		assertEquals(0, BeamGeometry.fade(0, 20, 4));
		assertEquals(0.5F, BeamGeometry.fade(2, 20, 4), 1e-6);
		assertEquals(1, BeamGeometry.fade(10, 20, 4));
		assertEquals(0.25F, BeamGeometry.fade(19, 20, 4), 1e-6);
		assertEquals(1, BeamGeometry.fade(10_000, 0, 4), "until stopped");
		assertEquals(0, BeamGeometry.fade(20, 20, 0));
	}

	@Test
	void colorsLerpPerChannelWithAlpha() {
		assertEquals(0x80804020, BeamGeometry.lerpColor(0xFFFF8040, 0x00000000, 0.5));
		assertEquals(0xFFFF8040, BeamGeometry.lerpColor(0xFFFF8040, 0x00000000, -3));
	}

	@Test
	void swingBladeSweepsFromUpperRightToLowerLeftInFrontOfTheEyes() {
		double[] eye = {0, 65.62, 0};
		// Yaw 0 looks along +Z; the holder's right is -X.
		double[] start = BeamGeometry.swingBlade(eye, 0F, 0F, 0, 0.6);
		double[] end = BeamGeometry.swingBlade(eye, 0F, 0F, 1, 0.6);
		assertTrue(start[1] > end[1], "starts high");
		assertTrue(start[0] < end[0], "starts on the right (-X)");
		assertTrue(start[2] > 0 && end[2] > 0, "in front");
		double band = Math.sqrt(Math.pow(start[0] - start[3], 2) + Math.pow(start[1] - start[4], 2)
				+ Math.pow(start[2] - start[5], 2));
		assertEquals(0.6, band, 1e-6);
	}
}
