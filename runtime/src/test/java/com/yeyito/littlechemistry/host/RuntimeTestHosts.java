package com.yeyito.littlechemistry.host;

/** Registers hosts in runtime unit tests without initializing the game runtime. */
public final class RuntimeTestHosts {
	private RuntimeTestHosts() {
	}

	public static RuntimeHost register(HostSpec spec) {
		return LcRuntime.add(spec);
	}

	public static void reset() {
		LcRuntime.resetForTests();
	}
}
