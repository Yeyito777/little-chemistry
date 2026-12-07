package com.yeyito.littlechemistry.client;

import net.fabricmc.api.ClientModInitializer;

/** The runtime mod's own client entrypoint (hosts may call {@link LcRuntimeClient#ensureInitialized} too). */
public final class RuntimeClientEntrypoint implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		LcRuntimeClient.ensureInitialized();
	}
}
