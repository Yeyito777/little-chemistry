package com.yeyito.littlechemistry.redstone;

import com.yeyito.littlechemistry.behavior.DynamicBlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Small redstone building blocks for generated block behavior: logic on powers (0-15), edge and change detection
 * (observer-like), latches and toggles, pulses, clocks, and timers. Stateful helpers keep their memory in the block's
 * persistent {@link DynamicBlockState} under {@code rs_<key>_...} ({@code key} is {@code [a-z0-9_]}), so they survive unloads and restarts and each placement
 * has its own; use a different {@code key} for each independent part inside one block.
 *
 * <pre>{@code
 * // a T flip-flop lamp: each button press toggles the output
 * public void blockTick(ServerLevel level, BlockPos pos, BlockState state, DynamicContentDefinition d) {
 *     boolean on = RedstoneParts.toggle(level, pos, "t", Sensors.redstoneIn(level, pos));
 *     DynamicBlockState.at(level, pos).setRedstone(on ? 15 : 0);
 * }
 * }</pre>
 */
public final class RedstoneParts {
	private static final String PREFIX = "rs_";
	public static final int MAX_PULSE_TICKS = 72_000;

	private RedstoneParts() {
	}

	// ---- Logic on powers ----

	/** 15 when every input is powered, else 0. */
	public static int and(int... inputs) {
		if (inputs.length == 0) return 0;
		for (int input : inputs) if (input <= 0) return 0;
		return 15;
	}

	/** 15 when any input is powered, else 0. */
	public static int or(int... inputs) {
		for (int input : inputs) if (input > 0) return 15;
		return 0;
	}

	/** 15 when exactly one of the two is powered. */
	public static int xor(int left, int right) {
		return (left > 0) != (right > 0) ? 15 : 0;
	}

	public static int not(int input) {
		return input > 0 ? 0 : 15;
	}

	/** A comparator in compare mode: {@code rear} when it is at least {@code side}, else 0. */
	public static int compare(int rear, int side) {
		return rear >= side ? clamp(rear) : 0;
	}

	/** A comparator in subtract mode. */
	public static int subtract(int rear, int side) {
		return clamp(rear - side);
	}

	public static int clamp(int power) {
		return Math.max(0, Math.min(15, power));
	}

	// ---- Edges, latches, change detection ----

	/** True on the tick {@code power} turns on (was 0 last call, now above 0). */
	public static boolean rising(ServerLevel level, BlockPos position, String key, int power) {
		return edge(level, position, key, power) > 0;
	}

	/** True on the tick {@code power} turns off. */
	public static boolean falling(ServerLevel level, BlockPos position, String key, int power) {
		return edge(level, position, key, power) < 0;
	}

	/** T flip-flop: flips its stored state on every rising edge of {@code input}; returns the state. */
	public static boolean toggle(ServerLevel level, BlockPos position, String key, int input) {
		DynamicBlockState state = DynamicBlockState.at(level, position);
		boolean on = state.getBoolean(PREFIX + key + "_on", false);
		if (edge(level, position, key, input) > 0) {
			on = !on;
			state.setBoolean(PREFIX + key + "_on", on);
		}
		return on;
	}

	/** SR latch: {@code set} powered turns it on, {@code reset} powered turns it off (reset wins); returns the state. */
	public static boolean latch(ServerLevel level, BlockPos position, String key, int set, int reset) {
		DynamicBlockState state = DynamicBlockState.at(level, position);
		boolean on = state.getBoolean(PREFIX + key + "_on", false);
		boolean next = reset > 0 ? false : set > 0 || on;
		if (next != on) state.setBoolean(PREFIX + key + "_on", next);
		return next;
	}

	/**
	 * Observer: true when the block (or fluid) at {@code watched}, which may be any loaded position, differs from
	 * what this call saw last time. The first call only remembers it. Pair with {@link #pulse} for an observer's blip.
	 */
	public static boolean changed(ServerLevel level, BlockPos position, String key, BlockPos watched) {
		if (!level.isLoaded(watched)) return false;
		BlockState seen = level.getBlockState(watched);
		long fingerprint = Block.getId(seen);
		if (level.getBlockEntity(watched) instanceof com.yeyito.littlechemistry.content.DynamicBlockEntity entity
				&& entity.contentId() != null) {
			fingerprint = fingerprint * 31 + entity.contentId().hashCode();
			fingerprint = fingerprint * 31 + entity.generatedStateSnapshot().hashCode();
		}
		return changed(level, position, key, fingerprint);
	}

	/** True when {@code value} differs from the value this call saw last time (first call remembers only). */
	public static boolean changed(ServerLevel level, BlockPos position, String key, long value) {
		DynamicBlockState state = DynamicBlockState.at(level, position);
		String stored = state.getString(PREFIX + key + "_seen", null);
		String current = Long.toString(value);
		if (current.equals(stored)) return false;
		state.setString(PREFIX + key + "_seen", current);
		return stored != null;
	}

	// ---- Pulses, clocks, timers ----

	/**
	 * Emits {@code power} out of every side now and turns it back off after {@code ticks} (engine-managed, survives a
	 * restart). Calling it again while on extends the pulse.
	 */
	public static void pulse(ServerLevel level, BlockPos position, int power, int ticks) {
		if (ticks < 1 || ticks > MAX_PULSE_TICKS) {
			throw new IllegalArgumentException("Pulse length must be 1-" + MAX_PULSE_TICKS + " ticks");
		}
		DynamicBlockState.at(level, position).setRedstone(clamp(power));
		RedstoneNetwork.require(level).pulse(level, position, level.getGameTime() + ticks);
	}

	/** True once every {@code periodTicks}, offset per position so many blocks do not all work on the same tick. */
	public static boolean every(ServerLevel level, BlockPos position, int periodTicks) {
		if (periodTicks <= 1) return true;
		return Math.floorMod(level.getGameTime() + position.asLong(), periodTicks) == 0;
	}

	/** A clock: 15 for the first {@code onTicks} of every {@code periodTicks}, else 0 (world-synchronized). */
	public static int clock(ServerLevel level, int periodTicks, int onTicks) {
		if (periodTicks <= 0) return 0;
		return Math.floorMod(level.getGameTime(), periodTicks) < onTicks ? 15 : 0;
	}

	/** Starts (or restarts) a timer that finishes {@code ticks} from now. */
	public static void startTimer(ServerLevel level, BlockPos position, String key, int ticks) {
		DynamicBlockState.at(level, position).setString(PREFIX + key + "_until",
				Long.toString(level.getGameTime() + Math.max(0, ticks)));
	}

	/** Ticks left on the timer; 0 once finished, -1 when it was never started or was cancelled. */
	public static long timerRemaining(ServerLevel level, BlockPos position, String key) {
		String until = DynamicBlockState.at(level, position).getString(PREFIX + key + "_until", null);
		if (until == null) return -1;
		try {
			return Math.max(0, Long.parseLong(until) - level.getGameTime());
		} catch (NumberFormatException invalid) {
			return -1;
		}
	}

	/** True exactly once when a started timer finishes (then it is cleared). */
	public static boolean timerFinished(ServerLevel level, BlockPos position, String key) {
		if (timerRemaining(level, position, key) != 0) return false;
		cancelTimer(level, position, key);
		return true;
	}

	public static void cancelTimer(ServerLevel level, BlockPos position, String key) {
		DynamicBlockState.at(level, position).remove(PREFIX + key + "_until");
	}

	/** -1 falling, +1 rising, 0 steady; remembers whether {@code power} was on. */
	private static int edge(ServerLevel level, BlockPos position, String key, int power) {
		DynamicBlockState state = DynamicBlockState.at(level, position);
		boolean was = state.getBoolean(PREFIX + key + "_in", false);
		boolean now = power > 0;
		if (was == now) return 0;
		state.setBoolean(PREFIX + key + "_in", now);
		return now ? 1 : -1;
	}
}
