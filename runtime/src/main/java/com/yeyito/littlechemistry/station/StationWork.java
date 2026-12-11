package com.yeyito.littlechemistry.station;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The work one station does toward its current craft. The host sets the {@linkplain #target target} whenever what the
 * station would make changes (a different craft resets progress); each server tick it calls {@link #tick}, which
 * advances progress by the mode's rule: MANUAL only while a player cranks, POWERED and AUTOMATED while the charge
 * source pays the profile's charge per tick (or freely when it asks for none). A finished craft is {@link #isDone()};
 * taking it calls {@link #consume()}. One instance per placed station, owned by the host's block or container.
 */
public final class StationWork {
	public enum State {
		/** Nothing to make, or the result needs no work. */
		IDLE,
		/** A MANUAL station has work to do and nobody is cranking. */
		WAITING_FOR_WORK,
		WORKING,
		/** A powered station has work to do and not enough charge. */
		NO_POWER,
		/** The craft is ready to take. */
		DONE,
		/** The result is deeper than this station may make. */
		OVER_CAP
	}

	/** Pays for one working tick. */
	@FunctionalInterface
	public interface ChargeSource {
		/** Takes exactly {@code amount} and returns true, or takes nothing and returns false. */
		boolean draw(long amount);

		ChargeSource NONE = amount -> amount <= 0;
	}

	private StationProfile profile;
	private long target;
	private int required;
	private int progress;
	private int outputDepth;
	private boolean overCap;
	private boolean prepaid;
	private State state = State.IDLE;
	private final Set<UUID> cranking = new HashSet<>();

	public StationWork(StationProfile profile) {
		this.profile = profile;
	}

	public StationProfile profile() {
		return profile;
	}

	public void setProfile(StationProfile newProfile) {
		if (newProfile.equals(profile)) return;
		profile = newProfile;
		retarget(target, outputDepth, true);
	}

	/**
	 * What the station would make now: {@code key} identifies the craft (0: nothing), {@code depth} its result's depth.
	 * A new key resets progress; the same key keeps it.
	 */
	public void target(long key, int depth) {
		retarget(key, depth, false);
	}

	private void retarget(long key, int depth, boolean force) {
		if (key == target && depth == outputDepth && !force) return;
		boolean sameCraft = key == target;
		target = key;
		outputDepth = Math.max(0, depth);
		overCap = key != 0 && !profile.allows(outputDepth);
		required = key == 0 || overCap ? 0 : StationLadder.workTicks(profile, outputDepth);
		if (!sameCraft) {
			progress = 0;
			if (!prepaidFor(key)) prepaid = false;
		}
		if (progress > required) progress = required;
		state = computeState(false, false);
	}

	private long prepaidKey;

	private boolean prepaidFor(long key) {
		return prepaid && prepaidKey == key;
	}

	/** The first craft of a fresh recipe needs no work: its wait was the AI building it. */
	public void prepay(long key) {
		prepaid = true;
		prepaidKey = key;
		if (key == target) state = computeState(false, false);
	}

	/** A player starts or stops working a MANUAL station. */
	public void crank(UUID player, boolean held) {
		if (held) cranking.add(player);
		else cranking.remove(player);
	}

	public boolean isCranked() {
		return !cranking.isEmpty();
	}

	public void stopAllCranking() {
		cranking.clear();
	}

	public Set<UUID> crankers() {
		return cranking;
	}

	/** One server tick of work; returns whether the visible state or progress changed. */
	public boolean tick(ChargeSource charge) {
		State before = state;
		int progressBefore = progress;
		boolean worked = false;
		boolean starved = false;
		if (needsWork()) {
			switch (profile.mode()) {
				case MANUAL -> worked = isCranked();
				case POWERED, AUTOMATED -> {
					long cost = profile.chargePerTick();
					if (cost <= 0 || charge.draw(cost)) worked = true;
					else starved = true;
				}
			}
			if (worked) progress = Math.min(required, progress + 1);
		}
		state = computeState(worked, starved);
		return state != before || progress != progressBefore;
	}

	private boolean needsWork() {
		return target != 0 && !overCap && required > 0 && progress < required && !prepaidFor(target);
	}

	private State computeState(boolean worked, boolean starved) {
		if (target == 0) return State.IDLE;
		if (overCap) return State.OVER_CAP;
		if (required == 0) return State.IDLE;
		if (progress >= required || prepaidFor(target)) return State.DONE;
		if (worked) return State.WORKING;
		if (starved) return State.NO_POWER;
		return profile.mode() == StationWorkMode.MANUAL ? State.WAITING_FOR_WORK
				: profile.chargePerTick() > 0 ? State.NO_POWER : State.WORKING;
	}

	/** Whether the current craft may be taken: no work needed, or the work is done. Never above the cap. */
	public boolean mayTake() {
		if (target == 0) return true;
		if (overCap) return false;
		return required == 0 || progress >= required || prepaidFor(target);
	}

	/** Whether a tick could change anything (the host may skip idle stations). */
	public boolean active() {
		return needsWork();
	}

	/** A craft was taken: the next one starts from zero. */
	public void consume() {
		if (prepaidFor(target)) prepaid = false;
		else progress = 0;
		state = computeState(false, false);
	}

	public State state() {
		return state;
	}

	public int progress() {
		return progress;
	}

	public int required() {
		return required;
	}

	public int outputDepth() {
		return outputDepth;
	}

	public long target() {
		return target;
	}

	public boolean isOverCap() {
		return overCap;
	}

	/** Restores saved progress for the same craft (e.g. after a restart). */
	public void restore(long key, int savedProgress) {
		if (key != target) return;
		progress = Math.max(0, Math.min(required, savedProgress));
		state = computeState(false, false);
	}

	public StationWorkStatus status(long charge, long chargeCapacity) {
		int requiredTier = overCap ? StationLadder.lowestFor(outputDepth).map(StationProfile::tier).orElse(-1) : -1;
		return new StationWorkStatus(profile.mode(), state, profile.tier(), profile.depthCap(), outputDepth, progress,
				required, requiredTier, charge, chargeCapacity, profile.chargePerTick());
	}
}
