package com.yeyito.littlechemistry.live.client;

import org.joml.Matrix3x2fStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class HudDrawStateTest {
	@Test
	void readsThePoseStackDepthOfTheRuntimeJoml() {
		Matrix3x2fStack pose = new Matrix3x2fStack(16);
		assertEquals(0, HudDrawState.poseDepth(pose));
		pose.pushMatrix();
		pose.pushMatrix();
		assertEquals(2, HudDrawState.poseDepth(pose));
	}
}
