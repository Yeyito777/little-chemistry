package com.yeyito.littlechemistry.progression;

/** Common registration of progression: the invented profession, attachments, payloads, and server events. */
public final class ProgressionServer {
	private ProgressionServer() {
	}

	public static void register() {
		InventedProfessions.register();
		ProgressionTrades.register();
		ProgressionPlayers.register();
		ProgressionCommands.register();
	}
}
