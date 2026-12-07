package com.yeyito.littlechemistry.ai.generation;

import java.io.IOException;

/** Internal terminal control flow for a verified recipe result that reuses an existing item. */
final class ExistingResultChosenException extends IOException {
	private final ExistingResult result;

	ExistingResultChosenException(ExistingResult result) {
		super("Existing result " + result.output());
		this.result = result;
	}

	ExistingResult result() {
		return result;
	}
}
