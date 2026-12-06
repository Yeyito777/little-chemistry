package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.network.AbilityStatePayload;

/**
 * The local player's synced ability state on a client, kept on the client's own tick clock. Regeneration runs here
 * too with the same rule and pauses as the server, so bars move smoothly between the server's updates. Holds no
 * client-only types, so common code ({@link Abilities}) can read it.
 */
public final class AbilityClientState {
	private static AbilityPlayerState state = new AbilityPlayerState();
	private static long now;
	private static final boolean[] KEYS = new boolean[DynamicAbility.KEY_SLOTS + 1];
	private static final java.util.Set<String> HELD = new java.util.HashSet<>();

	private AbilityClientState() {
	}

	public static synchronized void accept(AbilityStatePayload payload) {
		AbilityPlayerState next = new AbilityPlayerState();
		for (AbilityStatePayload.Meter meter : payload.meters()) {
			next.meters.put(meter.key(), meter.value());
			if (meter.pause() > 0) next.regenPausedUntil.put(meter.key(), now + meter.pause());
		}
		for (AbilityStatePayload.Timed cooldown : payload.cooldowns()) {
			next.cooldowns.put(cooldown.key(), new long[] {now + cooldown.remaining(), cooldown.total()});
		}
		for (AbilityStatePayload.Timed grant : payload.grants()) {
			next.grants.put(grant.key(), grant.remaining() < 0 ? AbilityPlayerState.PERMANENT : now + grant.remaining());
		}
		next.values.putAll(payload.values());
		next.texts.putAll(payload.texts());
		for (AbilityStatePayload.Timed timer : payload.timers()) {
			next.timers.put(timer.key(), new long[] {now + timer.remaining(), timer.total()});
		}
		state = next;
	}

	/** One client tick: advance the clock and predict regeneration. */
	public static synchronized void tick() {
		now++;
		AbilityIndex index = AbilityIndex.current();
		if (!index.isEmpty()) state.regenerate(index.meters(), now);
	}

	public static synchronized void reset() {
		state = new AbilityPlayerState();
		java.util.Arrays.fill(KEYS, false);
		HELD.clear();
	}

	public static synchronized void setKey(int slot, boolean down) {
		if (slot >= 1 && slot < KEYS.length) KEYS[slot] = down;
	}

	static synchronized boolean keyDown(int slot) {
		return slot >= 1 && slot < KEYS.length && KEYS[slot];
	}

	/** The local player's own key of {@code ability} ({@code content:id}) went down or up. */
	public static synchronized void setAbilityHeld(String ability, boolean down) {
		if (down) HELD.add(ability);
		else HELD.remove(ability);
	}

	static synchronized boolean abilityHeld(String ability) {
		return HELD.contains(ability);
	}

	/** The slot key, or the key of an ability whose default is that slot. */
	static synchronized boolean slotDown(int slot) {
		if (keyDown(slot)) return true;
		if (HELD.isEmpty()) return false;
		AbilityIndex index = AbilityIndex.current();
		for (String held : HELD) {
			AbilityIndex.AbilityEntry entry = index.ability(held);
			if (entry != null && entry.ability().key() == slot) return true;
		}
		return false;
	}

	public static synchronized long now() {
		return now;
	}

	/** The read-only view the HUD draws from (owned by the client thread). */
	public static synchronized AbilityPlayerState state() {
		return state;
	}

	static synchronized double meter(String key, DynamicMeter meter) {
		return state.meter(key, meter);
	}

	static synchronized int cooldown(String key) {
		return state.cooldownRemaining(key, now);
	}

	static synchronized double value(String key) {
		return state.value(key);
	}

	static synchronized int timer(String key) {
		return state.timerRemaining(key, now);
	}
}
