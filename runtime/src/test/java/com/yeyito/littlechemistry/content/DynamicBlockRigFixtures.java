package com.yeyito.littlechemistry.content;

/** Shared hand-made block rigs for tests in other packages. */
public final class DynamicBlockRigFixtures {
	private DynamicBlockRigFixtures() {
	}

	/** A one-cell block: a 16x2x16 base plus the water-wheel rig of {@code DynamicBlockRigTest}. */
	public static DynamicBlockModel wheelModel() throws Exception {
		return DynamicBlockRigTest.model(DynamicBlockRigTest.wheel());
	}
}
