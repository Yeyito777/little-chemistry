package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.ai.generation.GenerationJob;
import com.yeyito.littlechemistry.ai.generation.RecipeGenerationAgent;

import java.util.concurrent.CompletableFuture;
import java.util.function.IntSupplier;

/** The sweep's test for a recipe job whose completion was lost, and the outcome to complete it with. */
final class RecipeJobSweep {
	private RecipeJobSweep() {
	}

	/** True once a done job has stayed registered for two sweeps (its completion never ran). */
	static boolean stale(CompletableFuture<?> promise, GenerationJob journal, IntSupplier count, Runnable reset) {
		if (!promise.isDone() || journal != null && journal.suspended()) {
			reset.run();
			return false;
		}
		return count.getAsInt() >= 2;
	}

	static RecipeGenerationAgent.GeneratedRecipe resultOf(
			CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise) {
		return promise.isCompletedExceptionally() ? null : promise.getNow(null);
	}

	static Throwable failureOf(CompletableFuture<?> promise) {
		if (!promise.isCompletedExceptionally()) return null;
		try {
			promise.join();
			return null;
		} catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException failure) {
			return failure.getCause() != null ? failure.getCause() : failure;
		}
	}
}
