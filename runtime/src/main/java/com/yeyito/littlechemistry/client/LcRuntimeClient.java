package com.yeyito.littlechemistry.client;

/**
 * Client entry for mods that host the runtime: call {@link #ensureInitialized} from your client initializer. It
 * registers the runtime's renderers, payload receivers and client hooks once, whichever mod calls first.
 */
public final class LcRuntimeClient {
	private LcRuntimeClient() {
	}

	public static void ensureInitialized() {
		RuntimeClientBootstrap.initialize();
	}
}
