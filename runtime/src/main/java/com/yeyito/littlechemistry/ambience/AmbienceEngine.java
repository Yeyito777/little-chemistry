package com.yeyito.littlechemistry.ambience;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The pure mixing logic of one atmosphere for one listener, shared by the client and the headless preview: bed layer
 * levels that glide toward their conditions, the start fade, ducking, and the stinger timers (intervals, chance,
 * conditions, global quiet after a firing, never-repeat, echoes). It knows nothing of Minecraft: the caller supplies
 * an {@link AmbienceCondition.Probe} and plays what the {@link Sink} receives. Not thread-safe.
 */
public final class AmbienceEngine {
	/** Seconds to wait before checking again when a due stinger's condition does not hold. */
	static final float RETRY_MIN = 1, RETRY_MAX = 4;
	static final float START_FADE = 2.0F;
	static final float DUCK_ATTACK = 0.25F, DUCK_RELEASE = 1.5F;

	/** One sound to play now. */
	public record Firing(AmbienceStinger stinger, String sound, float volume, float pitch, float angle,
			boolean relativeToView, float distance, float elevation, int echo) {
		/** Volume after distance falloff: half at 16 blocks, a quarter at 48. */
		public float audibleVolume() {
			return volume * distanceGain(distance);
		}
	}

	public interface Sink {
		/** Plays a firing; false when it could not be placed (no matching block near), so the stinger retries soon. */
		boolean fire(Firing firing);
	}

	private final DynamicAtmosphere atmosphere;
	private final SplittableRandom random;
	private final float[] levels;
	private final double[] nextFire;
	private final int[][] recent;
	private final List<Pending> echoes = new ArrayList<>();
	private final double startAt;
	private double clock;
	private double quietUntil;
	private double duckUntil;
	private float duckAmount;
	private float duckLevel;
	private float master;
	private boolean leaving;
	private int fired;

	private record Pending(double at, Firing firing) {
	}

	/**
	 * @param startDelay seconds before the bed fades in and stinger timers start (a transition's bed delay)
	 */
	public AmbienceEngine(DynamicAtmosphere atmosphere, long seed, float startDelay) {
		this.atmosphere = atmosphere;
		this.random = new SplittableRandom(seed);
		this.levels = new float[atmosphere.beds().size()];
		this.nextFire = new double[atmosphere.stingers().size()];
		this.recent = new int[atmosphere.stingers().size()][];
		this.startAt = Math.max(0, startDelay);
		for (int index = 0; index < nextFire.length; index++) {
			AmbienceStinger stinger = atmosphere.stingers().get(index);
			nextFire[index] = startAt + uniform(stinger.minInterval(), stinger.maxInterval());
			recent[index] = new int[stinger.noRepeat()];
			java.util.Arrays.fill(recent[index], -1);
		}
	}

	public DynamicAtmosphere atmosphere() {
		return atmosphere;
	}

	public double clock() {
		return clock;
	}

	/** Advances {@code seconds} of time: layer levels, ducking, due stingers and echoes. */
	public void tick(float seconds, AmbienceCondition.Probe probe, Sink sink) {
		float dt = Math.max(0, Math.min(1, seconds));
		clock += dt;
		boolean started = clock >= startAt;
		if (leaving) master = Math.max(0, master - dt / START_FADE);
		else if (started) master = Math.min(1, master + dt / START_FADE);
		List<AmbienceLayer> beds = atmosphere.beds();
		for (int index = 0; index < beds.size(); index++) {
			AmbienceLayer layer = beds.get(index);
			float target = started && layer.when().test(probe) ? 1 : 0;
			float step = dt / layer.fade();
			levels[index] = target > levels[index] ? Math.min(target, levels[index] + step)
					: Math.max(target, levels[index] - step);
		}
		float duckTarget = clock < duckUntil ? duckAmount : 0;
		if (clock >= duckUntil) duckAmount = 0;
		duckLevel = duckTarget > duckLevel ? Math.min(duckTarget, duckLevel + dt / DUCK_ATTACK)
				: Math.max(duckTarget, duckLevel - dt / DUCK_RELEASE);
		if (!echoes.isEmpty()) {
			Iterator<Pending> iterator = echoes.iterator();
			while (iterator.hasNext()) {
				Pending pending = iterator.next();
				if (pending.at() <= clock) {
					iterator.remove();
					if (!leaving) sink.fire(pending.firing());
				}
			}
		}
		if (!started || leaving) return;
		List<AmbienceStinger> stingers = atmosphere.stingers();
		for (int index = 0; index < stingers.size(); index++) {
			if (clock < nextFire[index]) continue;
			AmbienceStinger stinger = stingers.get(index);
			if (clock < quietUntil) {
				nextFire[index] = quietUntil + uniform(0, 2);
			} else if (!stinger.when().test(probe)) {
				nextFire[index] = clock + uniform(RETRY_MIN, RETRY_MAX);
			} else if (random.nextDouble() >= stinger.chance()) {
				nextFire[index] = clock + uniform(stinger.minInterval(), stinger.maxInterval());
			} else if (fire(index, stinger, sink)) {
				nextFire[index] = clock + uniform(stinger.minInterval(), stinger.maxInterval());
			} else {
				nextFire[index] = clock + uniform(RETRY_MIN, RETRY_MAX);
			}
		}
	}

	/** Fires a stinger now, ignoring its timer and condition (behavior/host request). False if unknown or unplaced. */
	public boolean fireNow(String stingerId, Sink sink) {
		List<AmbienceStinger> stingers = atmosphere.stingers();
		for (int index = 0; index < stingers.size(); index++) {
			if (stingers.get(index).id().equals(stingerId)) return fire(index, stingers.get(index), sink);
		}
		return false;
	}

	private boolean fire(int index, AmbienceStinger stinger, Sink sink) {
		int pick = pickSound(index, stinger);
		float volume = (float) uniform(stinger.minVolume(), stinger.maxVolume());
		float pitch = (float) uniform(stinger.minPitch(), stinger.maxPitch());
		float distance = (float) uniform(stinger.minDistance(), stinger.maxDistance());
		float angle;
		float elevation;
		boolean relative = false;
		switch (stinger.placement()) {
			case BEHIND -> {
				angle = 180 + (float) uniform(-40, 40);
				relative = true;
				elevation = (float) uniform(-1, 2);
			}
			case ABOVE -> {
				angle = (float) uniform(0, 360);
				elevation = distance;
				distance = (float) uniform(0, Math.max(1, distance * 0.4));
			}
			case BELOW -> {
				angle = (float) uniform(0, 360);
				elevation = -distance;
				distance = (float) uniform(0, Math.max(1, distance * 0.4));
			}
			case HEAD -> {
				angle = 0;
				elevation = 0;
				distance = 0;
			}
			default -> {
				angle = (float) uniform(0, 360);
				elevation = (float) uniform(-0.15, 0.25) * distance;
			}
		}
		String sound = stinger.sounds().get(pick);
		Firing firing = new Firing(stinger, sound, volume, pitch, angle, relative, distance, elevation, 0);
		if (!sink.fire(firing)) return false;
		fired++;
		int[] last = recent[index];
		if (last.length > 0) {
			System.arraycopy(last, 0, last, 1, last.length - 1);
			last[0] = pick;
		}
		if (stinger.cooldown() > 0) quietUntil = Math.max(quietUntil, clock + stinger.cooldown());
		if (stinger.duck() > 0 && stinger.duckSeconds() > 0) {
			duckAmount = Math.max(clock < duckUntil ? duckAmount : 0, stinger.duck());
			duckUntil = Math.max(duckUntil, clock + stinger.duckSeconds());
		}
		float echoVolume = volume;
		for (int echo = 1; echo <= stinger.echoes(); echo++) {
			echoVolume *= stinger.echoDecay();
			float echoAngle = stinger.placement() == AmbienceStinger.Placement.HEAD ? 0
					: angle + 180 * (echo % 2) + (float) uniform(-50, 50);
			float echoDistance = stinger.placement() == AmbienceStinger.Placement.HEAD ? 0
					: Math.max(4, distance) * (1 + 0.35F * echo);
			echoes.add(new Pending(clock + stinger.echoDelay() * echo, new Firing(stinger, sound, echoVolume,
					pitch * (1 - 0.015F * echo), echoAngle, relative, echoDistance, elevation, echo)));
		}
		return true;
	}

	private int pickSound(int index, AmbienceStinger stinger) {
		int count = stinger.sounds().size();
		int[] last = recent[index];
		if (count <= 1) return 0;
		if (last.length == 0 || count <= last.length) return random.nextInt(count);
		for (int attempt = 0; attempt < 16; attempt++) {
			int pick = random.nextInt(count);
			boolean repeated = false;
			for (int previous : last) repeated |= previous == pick;
			if (!repeated) return pick;
		}
		for (int pick = 0; pick < count; pick++) {
			boolean repeated = false;
			for (int previous : last) repeated |= previous == pick;
			if (!repeated) return pick;
		}
		return 0;
	}

	/** The level a bed layer plays at now (0-1, before its own gain); includes the start fade and ducking. */
	public float layerLevel(int index) {
		return levels[index] * master * (1 - duckLevel);
	}

	/** The volume a bed layer plays at now: level x gain x master volume x optional per-player value. */
	public float layerVolume(int index, AmbienceCondition.Probe probe) {
		AmbienceLayer layer = atmosphere.beds().get(index);
		float scale = layer.gainValue() == null ? 1 : Math.max(0, Math.min(1, probe.value(layer.gainValue())));
		return layerLevel(index) * layer.gain() * atmosphere.volume() * scale;
	}

	/** Current duck depth 0-1 (also applied to music by the client). */
	public float duck() {
		return duckLevel;
	}

	public float master() {
		return master;
	}

	public int fired() {
		return fired;
	}

	/** Fades everything out over the start fade; stingers stop. */
	public void leave() {
		leaving = true;
	}

	public boolean silent() {
		return leaving && master <= 0;
	}

	/** Seconds until stinger {@code index} is next due (for listings). */
	public double dueIn(int index) {
		return nextFire[index] - clock;
	}

	private double uniform(double min, double max) {
		return max <= min ? min : min + random.nextDouble() * (max - min);
	}

	/** Loudness of a sound {@code blocks} away: 1 at the ear, 1/2 at 16 blocks, 1/4 at 48. */
	public static float distanceGain(float blocks) {
		return 1.0F / (1.0F + Math.max(0, blocks) / 16.0F);
	}
}
