package com.yeyito.littlechemistry.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Runtime entry points called by bytecode that {@link HookTransformer} injects into hooked methods. Must stay public
 * and loaded by the same class loader as Minecraft, which is true for every class of this mod.
 */
public final class LiveHooks {
	/** Returned by {@link #enter} when the original body should run. */
	public static final Object CONTINUE = new Object();

	private static volatile Slot[] slots = new Slot[0];

	private LiveHooks() {
	}

	/** Threads whose calls run handlers by default: the server thread and the client render thread. */
	private static volatile Thread serverThread;
	private static volatile Thread clientThread;

	static void setServerThread(Thread thread) {
		serverThread = thread;
	}

	public static void setClientThread(Thread thread) {
		clientThread = thread;
	}

	/**
	 * While a server shuts down it saves every entity and closes the chunk system; a handler that reads the world then
	 * (say, a block under an entity being saved) waits for a chunk load that never comes and the stop hangs until the
	 * watchdog kills it, losing what was not yet saved. Server-side handlers are off from stopping until next start.
	 */
	private static volatile boolean serverStopping;

	static void setServerStopping(boolean stopping) {
		serverStopping = stopping;
	}

	/** Depth of sections (entity saving) on this thread in which no generated handler runs. */
	private static final ThreadLocal<int[]> SUSPENDED = ThreadLocal.withInitial(() -> new int[1]);

	public static void suspendOnThisThread() {
		SUSPENDED.get()[0]++;
	}

	public static void resumeOnThisThread() {
		int[] depth = SUSPENDED.get();
		if (depth[0] > 0) depth[0]--;
	}

	/**
	 * Background threads (chunk generation, saving, lighting, networking) also call hooked methods. A handler there
	 * that touches the world can deadlock the server, so handlers only run there when registered with anyThread.
	 */
	private static boolean runs(Registration registration) {
		Thread current = Thread.currentThread();
		if (serverStopping && current != clientThread) return false;
		if (SUSPENDED.get()[0] > 0) return false;
		if (registration.anyThread) return true;
		return current == serverThread || current == clientThread;
	}

	record Registration(HookOwner owner, HookHandler handler, boolean anyThread) {
	}

	/** Handlers of one hooked method body, swapped copy-on-write so the game threads never lock. */
	static final class Slot {
		final HookTarget target;
		volatile Registration[] before = new Registration[0];
		volatile Registration[] after = new Registration[0];

		Slot(HookTarget target) {
			this.target = target;
		}

		boolean empty() {
			return before.length == 0 && after.length == 0;
		}
	}

	static synchronized int allocate(HookTarget target) {
		Slot[] current = slots;
		for (int id = 0; id < current.length; id++) {
			if (current[id].target.equals(target)) return id;
		}
		Slot[] grown = Arrays.copyOf(current, current.length + 1);
		grown[current.length] = new Slot(target);
		slots = grown;
		return current.length;
	}

	static Slot slot(int id) {
		Slot[] current = slots;
		return id >= 0 && id < current.length ? current[id] : null;
	}

	static synchronized void add(int id, boolean before, HookOwner owner, HookHandler handler, boolean anyThread) {
		Slot slot = slot(id);
		Registration registration = new Registration(owner, handler, anyThread);
		if (before) {
			Registration[] grown = Arrays.copyOf(slot.before, slot.before.length + 1);
			grown[slot.before.length] = registration;
			slot.before = grown;
		} else {
			Registration[] grown = Arrays.copyOf(slot.after, slot.after.length + 1);
			grown[slot.after.length] = registration;
			slot.after = grown;
		}
	}

	/** Removes every handler of an owner and returns the targets left with no handlers at all. */
	static synchronized List<HookTarget> removeOwner(HookOwner owner) {
		List<HookTarget> emptied = new ArrayList<>();
		for (Slot slot : slots) {
			boolean had = !slot.empty();
			slot.before = Arrays.stream(slot.before).filter(r -> r.owner != owner).toArray(Registration[]::new);
			slot.after = Arrays.stream(slot.after).filter(r -> r.owner != owner).toArray(Registration[]::new);
			if (had && slot.empty()) emptied.add(slot.target);
		}
		return emptied;
	}

	static synchronized boolean hasHandlers(HookTarget target) {
		for (Slot slot : slots) {
			if (slot.target.equals(target)) return !slot.empty();
		}
		return false;
	}

	public static Object enter(int id, Object self, Object[] arguments) {
		Slot slot = slot(id);
		if (slot == null) return CONTINUE;
		Registration[] before = slot.before;
		if (before.length == 0) return CONTINUE;
		HookCall call = new HookCall(slot.target, self, arguments, null);
		for (Registration registration : before) {
			if (!registration.owner.enabled() || !runs(registration)) continue;
			try {
				registration.handler.handle(call);
			} catch (Throwable failure) {
				registration.owner.reportFailure(slot.target, failure);
				continue;
			}
			if (call.cancelled()) return call.returnValue();
		}
		return CONTINUE;
	}

	public static Object exit(int id, Object self, Object[] arguments, Object returnValue) {
		Slot slot = slot(id);
		if (slot == null) return returnValue;
		Registration[] after = slot.after;
		if (after.length == 0) return returnValue;
		HookCall call = new HookCall(slot.target, self, arguments, returnValue);
		for (Registration registration : after) {
			if (!registration.owner.enabled() || !runs(registration)) continue;
			Object before = call.returnValue();
			try {
				registration.handler.handle(call);
			} catch (Throwable failure) {
				call.setReturnValue(before);
				registration.owner.reportFailure(slot.target, failure);
			}
		}
		return call.returnValue();
	}

	// Lenient unboxing used by injected code: null becomes zero/false, any Number converts.
	public static int asInt(Object value) {
		if (value instanceof Number number) return number.intValue();
		if (value instanceof Character character) return character;
		if (value instanceof Boolean bool) return bool ? 1 : 0;
		return 0;
	}

	public static long asLong(Object value) {
		if (value instanceof Number number) return number.longValue();
		if (value instanceof Character character) return character;
		return 0L;
	}

	public static float asFloat(Object value) {
		return value instanceof Number number ? number.floatValue() : 0.0F;
	}

	public static double asDouble(Object value) {
		return value instanceof Number number ? number.doubleValue() : 0.0D;
	}

	public static boolean asBoolean(Object value) {
		if (value instanceof Boolean bool) return bool;
		if (value instanceof Number number) return number.intValue() != 0;
		return false;
	}

	public static byte asByte(Object value) {
		return (byte) asInt(value);
	}

	public static short asShort(Object value) {
		return (short) asInt(value);
	}

	public static char asChar(Object value) {
		return (char) asInt(value);
	}
}
