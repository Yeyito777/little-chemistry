package com.yeyito.littlechemistry.progression;

/** Shares the sample spec with tests in other packages. */
public final class DynamicProgressionSpecTestAccess {
	private DynamicProgressionSpecTestAccess() {
	}

	public static DynamicProgressionSpec gemcutter() {
		return DynamicProgressionSpecTest.gemcutter();
	}
}
