package com.yeyito.littlechemistry.content;

/** Shared hand-made player forms for tests in other packages. */
public final class DynamicPlayerFormFixtures {
	private DynamicPlayerFormFixtures() {
	}

	public static DynamicPlayerForm wings() throws Exception {
		return DynamicPlayerFormTest.wings();
	}

	public static DynamicPlayerPose staffSpin() {
		return DynamicPlayerFormTest.staffSpin();
	}
}
