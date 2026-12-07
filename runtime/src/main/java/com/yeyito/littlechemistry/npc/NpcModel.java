package com.yeyito.littlechemistry.npc;

import java.io.IOException;
import java.time.Duration;

/** Where NPC replies come from: Exocortex in game, a fake in tests. Calls block; never call on the server thread. */
public interface NpcModel {
	/** Starts a conversation with this system prompt; returns its id. */
	String open(String title, String systemPrompt) throws IOException, InterruptedException;

	/** One turn: the reply text and what it cost. */
	Turn send(String conversation, String text, Duration timeout) throws IOException, InterruptedException;

	/** Ends a conversation; never throws. */
	void close(String conversation);

	/**
	 * A finished turn. {@code contextTokens} is the prompt size the model read on its last round (system prompt and
	 * history; much of it cached after the first turn), {@code outputTokens} what it wrote.
	 */
	record Turn(String text, long outputTokens, long contextTokens, long durationMs, boolean apiCredits) {
	}

	/** The conversation no longer exists (the daemon crashed or deleted it); a new one may replace it. */
	final class GoneException extends IOException {
		public GoneException(String message) {
			super(message);
		}
	}
}
