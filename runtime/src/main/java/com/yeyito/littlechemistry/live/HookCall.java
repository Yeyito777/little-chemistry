package com.yeyito.littlechemistry.live;

/**
 * One invocation of a hooked Minecraft method, shared by every handler of that invocation.
 *
 * <p>{@code before} handlers may read and replace arguments, or {@link #cancel(Object)} the original body and return
 * their own value. {@code after} handlers run when the method returns normally and may read or replace
 * {@link #returnValue()}. Primitive arguments and results are boxed ({@code int} as {@link Integer}, and so on).</p>
 */
public final class HookCall {
	private final HookTarget target;
	private final Object self;
	private final Object[] arguments;
	private Object returnValue;
	private boolean cancelled;

	HookCall(HookTarget target, Object self, Object[] arguments, Object returnValue) {
		this.target = target;
		this.self = self;
		this.arguments = arguments;
		this.returnValue = returnValue;
	}

	/** The receiver ({@code this}) of the hooked method; {@code null} for static methods. */
	@SuppressWarnings("unchecked")
	public <T> T self() {
		return (T) self;
	}

	/** The live argument array. Changes made by {@code before} handlers are passed to the original body. */
	public Object[] args() {
		return arguments;
	}

	@SuppressWarnings("unchecked")
	public <T> T arg(int index) {
		return (T) arguments[index];
	}

	public void setArg(int index, Object value) {
		arguments[index] = value;
	}

	/** Skips the original method body and returns the given value (ignored for void methods and constructors). */
	public void cancel(Object returnValue) {
		this.cancelled = true;
		this.returnValue = returnValue;
	}

	/** Skips the original method body; non-void methods return null / zero / false. */
	public void cancel() {
		cancel(null);
	}

	public boolean cancelled() {
		return cancelled;
	}

	/** Undoes a cancel whose handler failed or returned an unusable value, so the original body runs. */
	void uncancel() {
		cancelled = false;
		returnValue = null;
	}

	/** The value about to be returned: the original result in {@code after} handlers. */
	@SuppressWarnings("unchecked")
	public <T> T returnValue() {
		return (T) returnValue;
	}

	public void setReturnValue(Object value) {
		this.returnValue = value;
	}

	/** Binary class name that declares the hooked method, for example {@code net.minecraft.world.entity.LivingEntity}. */
	public String owner() {
		return target.owner().replace('/', '.');
	}

	public String methodName() {
		return target.name();
	}

	/** JVM method descriptor, for distinguishing overloads hooked by name. */
	public String descriptor() {
		return target.descriptor();
	}
}
