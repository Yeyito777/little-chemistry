package com.yeyito.littlechemistry.ability;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * One player's meters, cooldowns, grants, and HUD values, keyed {@code content:id}. Times are absolute ticks of a
 * clock (the server's tick counter, or the client's own); the saved form stores what remains, so a value survives a
 * restart with the same time left. Not thread-safe: the server thread (or client thread) owns it.
 */
public final class AbilityPlayerState {
	public static final long PERMANENT = Long.MAX_VALUE;
	final Map<String, Double> meters = new HashMap<>();
	final Map<String, Long> regenPausedUntil = new HashMap<>();
	final Map<String, long[]> cooldowns = new HashMap<>();
	final Map<String, Long> grants = new HashMap<>();
	final Map<String, Double> values = new HashMap<>();
	final Map<String, String> texts = new HashMap<>();
	final Map<String, long[]> timers = new HashMap<>();
	final boolean[] keys = new boolean[DynamicAbility.KEY_SLOTS + 1];
	/** Abilities ({@code content:id}) whose own key is held now (clients that bind keys per ability); not saved. */
	final java.util.Set<String> heldAbilities = new java.util.HashSet<>();
	/** This player's client sends slot keys only (6.1.0 and older): an ability's key is its slot key. */
	boolean legacyKeys;
	/** Something changed that the client must see now. */
	boolean dirty = true;
	/** Only regeneration moved; the client predicts it, so this is sent at a slower cadence. */
	boolean regenDirty;

	/** The meter's value, or its initial value when this player never had one. */
	public double meter(String key, DynamicMeter meter) {
		Double value = meters.get(key);
		return value == null ? meter.initial() : meter.clamp(value);
	}

	/** Sets a meter (clamped); returns the new value. Moving away from rest pauses regeneration. */
	public double setMeter(String key, DynamicMeter meter, double value, long now) {
		double before = meter(key, meter);
		double after = meter.clamp(value);
		if (after != before || !meters.containsKey(key)) {
			meters.put(key, after);
			if (meter.regenDelayTicks() > 0 && meter.movesAwayFromRest(before, after)) {
				regenPausedUntil.put(key, now + meter.regenDelayTicks());
			}
			dirty = true;
		}
		return after;
	}

	/** Advances one tick of regeneration for every listed meter; materializes meters that start away from rest. */
	public void regenerate(List<AbilityIndex.MeterEntry> entries, long now) {
		for (AbilityIndex.MeterEntry entry : entries) {
			DynamicMeter meter = entry.meter();
			if (meter.regenPerSecond() == 0) continue;
			double value = meter(entry.key(), meter);
			if (value == meter.rest()) continue;
			Long paused = regenPausedUntil.get(entry.key());
			if (paused != null) {
				if (paused > now) continue;
				regenPausedUntil.remove(entry.key());
			}
			meters.put(entry.key(), meter.regenerate(value, 1));
			regenDirty = true;
		}
	}

	public int pauseRemaining(String key, long now) {
		Long paused = regenPausedUntil.get(key);
		return paused == null || paused <= now ? 0 : (int) Math.min(Integer.MAX_VALUE, paused - now);
	}

	public int cooldownRemaining(String key, long now) {
		long[] cooldown = cooldowns.get(key);
		return cooldown == null || cooldown[0] <= now ? 0 : (int) Math.min(Integer.MAX_VALUE, cooldown[0] - now);
	}

	public int cooldownTotal(String key) {
		long[] cooldown = cooldowns.get(key);
		return cooldown == null ? 0 : (int) cooldown[1];
	}

	public void setCooldown(String key, int ticks, long now) {
		if (ticks <= 0) {
			if (cooldowns.remove(key) != null) dirty = true;
			return;
		}
		cooldowns.put(key, new long[] {now + ticks, ticks});
		dirty = true;
	}

	public boolean granted(String key, long now) {
		Long until = grants.get(key);
		return until != null && until > now;
	}

	/** Grants for {@code ticks} (0 or less = until revoked). */
	public void grant(String key, int ticks, long now) {
		grants.put(key, ticks <= 0 ? PERMANENT : now + ticks);
		dirty = true;
	}

	public void revoke(String key) {
		if (grants.remove(key) != null) dirty = true;
	}

	public int grantRemaining(String key, long now) {
		Long until = grants.get(key);
		if (until == null || until <= now) return 0;
		return until == PERMANENT ? -1 : (int) Math.min(Integer.MAX_VALUE, until - now);
	}

	public double value(String key) {
		Double value = values.get(key);
		return value == null ? 0.0 : value;
	}

	public boolean hasValue(String key) {
		return values.containsKey(key);
	}

	public void setValue(String key, double value) {
		if (!Double.isFinite(value)) throw new IllegalArgumentException("HUD value " + key + " must be finite");
		Double before = values.put(key, value);
		if (before == null || before != value) dirty = true;
	}

	public String text(String key) {
		return texts.getOrDefault(key, "");
	}

	public void setText(String key, String text) {
		String value = text == null ? "" : text.length() > 64 ? text.substring(0, 64) : text;
		if (!value.equals(texts.put(key, value))) dirty = true;
	}

	public int timerRemaining(String key, long now) {
		long[] timer = timers.get(key);
		return timer == null || timer[0] <= now ? 0 : (int) Math.min(Integer.MAX_VALUE, timer[0] - now);
	}

	public int timerTotal(String key) {
		long[] timer = timers.get(key);
		return timer == null ? 0 : (int) timer[1];
	}

	public void setTimer(String key, int ticks, long now) {
		if (ticks <= 0) timers.remove(key);
		else timers.put(key, new long[] {now + ticks, ticks});
		dirty = true;
	}

	public boolean keyDown(int slot) {
		return slot >= 1 && slot < keys.length && keys[slot];
	}

	public boolean abilityHeld(String ability) {
		return heldAbilities.contains(ability);
	}

	/** Forgets every held key (respawn, join). */
	void releaseKeys() {
		java.util.Arrays.fill(keys, false);
		heldAbilities.clear();
	}

	/** Drops expired cooldowns, grants and timers so the state stays small. */
	public void expire(long now) {
		if (cooldowns.values().removeIf(cooldown -> cooldown[0] <= now)) dirty = true;
		if (grants.values().removeIf(until -> until <= now)) dirty = true;
		if (timers.values().removeIf(timer -> timer[0] <= now)) dirty = true;
	}

	/** Forgets everything owned by content that no longer exists. */
	public void prune(Predicate<String> ownerExists) {
		Predicate<String> stale = key -> {
			int colon = key.indexOf(':');
			return colon <= 0 || !ownerExists.test(key.substring(0, colon));
		};
		boolean changed = meters.keySet().removeIf(stale);
		regenPausedUntil.keySet().removeIf(stale);
		changed |= cooldowns.keySet().removeIf(stale);
		changed |= grants.keySet().removeIf(stale);
		changed |= values.keySet().removeIf(stale);
		changed |= texts.keySet().removeIf(stale);
		changed |= timers.keySet().removeIf(stale);
		if (changed) dirty = true;
	}

	/** Saved form: remaining ticks instead of absolute ones; -1 grant = permanent. */
	record Saved(Map<String, Double> meters, Map<String, List<Integer>> cooldowns, Map<String, Integer> grants,
			Map<String, Double> values, Map<String, String> texts, Map<String, List<Integer>> timers) {
	}

	/** The persistent codec; {@code clock} is read at load and save time. */
	public static Codec<AbilityPlayerState> codec(LongSupplier clock) {
		Codec<Saved> saved = RecordCodecBuilder.create(instance -> instance.group(
				Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("meters", Map.of()).forGetter(Saved::meters),
				Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()).optionalFieldOf("cooldowns", Map.of())
						.forGetter(Saved::cooldowns),
				Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("grants", Map.of()).forGetter(Saved::grants),
				Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("values", Map.of()).forGetter(Saved::values),
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("texts", Map.of()).forGetter(Saved::texts),
				Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()).optionalFieldOf("timers", Map.of())
						.forGetter(Saved::timers)
		).apply(instance, Saved::new));
		return saved.xmap(value -> fromSaved(value, clock.getAsLong()), state -> state.toSaved(clock.getAsLong()));
	}

	Saved toSaved(long now) {
		Map<String, List<Integer>> savedCooldowns = new HashMap<>();
		cooldowns.forEach((key, cooldown) -> {
			if (cooldown[0] > now) savedCooldowns.put(key, List.of((int) (cooldown[0] - now), (int) cooldown[1]));
		});
		Map<String, Integer> savedGrants = new HashMap<>();
		grants.forEach((key, until) -> {
			if (until > now) savedGrants.put(key, until == PERMANENT ? -1 : (int) Math.min(Integer.MAX_VALUE, until - now));
		});
		Map<String, List<Integer>> savedTimers = new HashMap<>();
		timers.forEach((key, timer) -> {
			if (timer[0] > now) savedTimers.put(key, List.of((int) (timer[0] - now), (int) timer[1]));
		});
		return new Saved(Map.copyOf(meters), savedCooldowns, savedGrants, Map.copyOf(values), Map.copyOf(texts), savedTimers);
	}

	static AbilityPlayerState fromSaved(Saved saved, long now) {
		AbilityPlayerState state = new AbilityPlayerState();
		saved.meters().forEach((key, value) -> {
			if (Double.isFinite(value)) state.meters.put(key, value);
		});
		saved.cooldowns().forEach((key, value) -> {
			if (value.size() == 2 && value.get(0) > 0) state.cooldowns.put(key, new long[] {now + value.get(0), value.get(1)});
		});
		saved.grants().forEach((key, value) -> {
			if (value < 0) state.grants.put(key, PERMANENT);
			else if (value > 0) state.grants.put(key, now + value);
		});
		saved.values().forEach((key, value) -> {
			if (Double.isFinite(value)) state.values.put(key, value);
		});
		state.texts.putAll(saved.texts());
		saved.timers().forEach((key, value) -> {
			if (value.size() == 2 && value.get(0) > 0) state.timers.put(key, new long[] {now + value.get(0), value.get(1)});
		});
		return state;
	}
}
