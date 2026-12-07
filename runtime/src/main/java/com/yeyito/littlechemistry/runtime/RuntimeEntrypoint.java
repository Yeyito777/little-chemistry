package com.yeyito.littlechemistry.runtime;

import com.yeyito.littlechemistry.host.LcRuntime;
import net.fabricmc.api.ModInitializer;

/** The runtime mod's own entrypoint: initializes the runtime whether or not a host has registered yet. */
public final class RuntimeEntrypoint implements ModInitializer {
	@Override
	public void onInitialize() {
		LcRuntime.ensureInitialized();
	}
}
