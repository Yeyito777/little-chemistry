package com.yeyito.littlechemistry.livefixture;

/** Referenced only after its hook is registered, so the JVM defines it already instrumented. */
public final class LateFixture {
	private LateFixture() {
	}

	public static int value() {
		return 1;
	}
}
