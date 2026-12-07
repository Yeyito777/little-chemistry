package com.yeyito.littlechemistry.live;

/**
 * Handlers attached to one or more method bodies ({@link Live#hook}). Every call returns this hook for chaining.
 * Handlers stay attached until the owning feature is disabled.
 */
public interface Hook {
	/** Runs at method entry (after the super constructor call for constructors). */
	Hook before(HookHandler handler);

	/** Runs before every normal return. Not run when the method throws or a before handler cancelled it. */
	Hook after(HookHandler handler);

	/** Replaces the body: shorthand for a before handler that always cancels with the handler's result. */
	Hook replace(java.util.function.Function<HookCall, Object> body);

	/**
	 * Handlers registered after this call also run on background threads (chunk generation, saving, lighting,
	 * networking). By default they run only on the server thread and the client render thread, because touching the
	 * world from a background thread can deadlock the server. Only use this for code that never reads or changes the
	 * world, or that must change world generation itself.
	 */
	Hook anyThread();

	/** The concrete method bodies this hook resolved to. */
	java.util.List<HookTarget> targets();
}
