package com.yeyito.littlechemistry.station;

import com.google.gson.JsonObject;

import java.util.Objects;
import java.util.OptionalInt;

/**
 * What a crafting station is in the host's ladder: its key ({@code minecraft:crafting_table}, a host block id, an AI
 * workstation's content id, or a host-chosen key such as {@code hands}), display name, tier, work mode, the deepest
 * item it may make ({@link #UNCAPPED} for none), its speed (work time is divided by it), and the charge a working tick
 * draws. {@code onLadder} marks the stations a player climbs; refusals name the next one of those.
 */
public record StationProfile(String key, String name, int tier, StationWorkMode mode, int depthCap, double speed,
		long chargePerTick, boolean onLadder) {
	public static final int UNCAPPED = Integer.MAX_VALUE;

	public StationProfile {
		Objects.requireNonNull(key, "key");
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(mode, "mode");
		if (key.isBlank()) throw new IllegalArgumentException("Station key is required");
		if (tier < 0 || tier > 100) throw new IllegalArgumentException("Station tier must be 0-100");
		if (depthCap < 0) throw new IllegalArgumentException("Station depth cap must be >= 0");
		if (!(speed > 0) || speed > 1000) throw new IllegalArgumentException("Station speed must be > 0 and <= 1000");
		if (chargePerTick < 0) throw new IllegalArgumentException("Station charge per tick must be >= 0");
	}

	public static StationProfile of(String key, String name, int tier, StationWorkMode mode, int depthCap,
			double speed) {
		return new StationProfile(key, name, tier, mode, depthCap, speed, 0, true);
	}

	public StationProfile withChargePerTick(long charge) {
		return new StationProfile(key, name, tier, mode, depthCap, speed, charge, onLadder);
	}

	public StationProfile offLadder() {
		return new StationProfile(key, name, tier, mode, depthCap, speed, chargePerTick, false);
	}

	public StationProfile withKey(String newKey, String newName) {
		return new StationProfile(newKey, newName, tier, mode, depthCap, speed, chargePerTick, onLadder);
	}

	public OptionalInt cap() {
		return depthCap == UNCAPPED ? OptionalInt.empty() : OptionalInt.of(depthCap);
	}

	public boolean allows(int depth) {
		return depth <= depthCap;
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("key", key);
		json.addProperty("name", name);
		json.addProperty("tier", tier);
		json.addProperty("mode", mode.id());
		if (depthCap != UNCAPPED) json.addProperty("depthCap", depthCap);
		json.addProperty("speed", speed);
		return json;
	}
}
