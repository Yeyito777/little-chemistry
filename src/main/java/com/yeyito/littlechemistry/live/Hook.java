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

	/** The concrete method bodies this hook resolved to. */
	java.util.List<HookTarget> targets();
}
