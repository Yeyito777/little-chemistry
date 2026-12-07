package com.yeyito.littlechemistry.host;

/** Registers hosts in unit tests without initializing the game runtime. */
public final class TestHosts {
	private TestHosts() {
	}

	public static RuntimeHost register(HostSpec spec) {
		return LcRuntime.add(spec);
	}

	public static void reset() {
		LcRuntime.resetForTests();
	}
}
