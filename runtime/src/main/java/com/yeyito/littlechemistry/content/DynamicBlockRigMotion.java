package com.yeyito.littlechemistry.content;

import java.util.Arrays;

/**
 * Per placed block, what its rig's {@code state.<name>} and {@code spin.<name>} read: each state eases from the value
 * shown when its target changed toward the new target over the rig's ease time (smoothstep), and its spin is the
 * running integral of the shown value over seconds. A block's first targets are shown at once, so loading a chunk never
 * replays a transition. Time is seconds of world time; every client runs its own motion from the same synchronized
 * targets.
 */
public final class DynamicBlockRigMotion {
	/** Longest step integrated at once, so a frozen client does not jump a spinning part by minutes. */
	private static final double MAX_STEP_SECONDS = 0.5;

	private final double[] ease;
	private final double[] from;
	private final double[] to;
	private final double[] start;
	private final double[] shown;
	private final double[] spin;
	private boolean started;
	private double lastTime;

	public DynamicBlockRigMotion(DynamicBlockRig rig) {
		int count = rig.rig().states().size();
		ease = new double[count];
		for (int index = 0; index < count; index++) ease[index] = rig.ease(rig.rig().states().get(index));
		from = new double[count];
		to = new double[count];
		start = new double[count];
		shown = new double[count];
		spin = new double[count];
	}

	public int states() {
		return ease.length;
	}

	/** Sets every state's target; call before {@link #advance} each update. */
	public void target(double[] targets, double now) {
		if (!started) {
			System.arraycopy(targets, 0, to, 0, to.length);
			System.arraycopy(targets, 0, from, 0, from.length);
			System.arraycopy(targets, 0, shown, 0, shown.length);
			Arrays.fill(start, now);
			lastTime = now;
			started = true;
			return;
		}
		for (int index = 0; index < to.length; index++) {
			if (targets[index] == to[index]) continue;
			from[index] = valueAt(index, now);
			to[index] = targets[index];
			start[index] = now;
		}
	}

	/** Moves the shown values to {@code now} and integrates the spins. */
	public void advance(double now) {
		if (!started) return;
		double step = Math.clamp(now - lastTime, 0.0, MAX_STEP_SECONDS);
		lastTime = Math.max(lastTime, now);
		for (int index = 0; index < shown.length; index++) {
			double next = valueAt(index, now);
			spin[index] += (shown[index] + next) * 0.5 * step;
			shown[index] = next;
		}
	}

	public double shown(int state) {
		return shown[state];
	}

	public double spin(int state) {
		return spin[state];
	}

	/** True while any state is still on its way to its target. */
	public boolean moving(double now) {
		for (int index = 0; index < shown.length; index++) {
			if (ease[index] > 0 && now - start[index] < ease[index] && from[index] != to[index]) return true;
		}
		return false;
	}

	/** Writes {@code state.*} at {@code base} and {@code spin.*} right after them, as a block rig's pose reads them. */
	public void write(double[] sources, int base) {
		System.arraycopy(shown, 0, sources, base, shown.length);
		System.arraycopy(spin, 0, sources, base + shown.length, spin.length);
	}

	private double valueAt(int index, double now) {
		if (ease[index] <= 0) return to[index];
		double t = Math.clamp((now - start[index]) / ease[index], 0.0, 1.0);
		double eased = t * t * (3 - 2 * t);
		return from[index] + (to[index] - from[index]) * eased;
	}

	/** A synchronized generated-state string as a rig number: numbers as written, true/false as 1/0, else 0. */
	public static double parse(String value) {
		if (value == null || value.isEmpty()) return 0;
		if (value.equalsIgnoreCase("true")) return 1;
		if (value.equalsIgnoreCase("false")) return 0;
		try {
			double parsed = Double.parseDouble(value);
			return Double.isFinite(parsed) ? parsed : 0;
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}
}
