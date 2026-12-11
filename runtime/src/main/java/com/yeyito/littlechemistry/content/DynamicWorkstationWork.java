package com.yeyito.littlechemistry.content;

import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.station.StationWorkMode;

/**
 * Where an AI workstation sits on its host's station ladder and how it works: its {@code tier} (the host's ladder
 * gives each tier a depth cap and speed), its work {@code mode} (MANUAL: a player cranks it in its screen; POWERED:
 * it draws {@code chargePerTick} from its own energy buffer while working; AUTOMATED: it works alone, fed by hoppers or
 * pipes), and the engine then gates {@code tryCompleteRecipe} on that work.
 */
public record DynamicWorkstationWork(int tier, StationWorkMode mode, long chargePerTick) {
	public static final int MAX_TIER = 10;
	public static final long MAX_CHARGE_PER_TICK = 100_000;

	public DynamicWorkstationWork {
		if (tier < 0 || tier > MAX_TIER) throw new IllegalArgumentException("Workstation tier must be 0-" + MAX_TIER);
		if (mode == null) throw new IllegalArgumentException("Workstation work mode is required");
		if (chargePerTick < 0 || chargePerTick > MAX_CHARGE_PER_TICK) {
			throw new IllegalArgumentException("Workstation chargePerTick must be 0-" + MAX_CHARGE_PER_TICK);
		}
		if (mode == StationWorkMode.POWERED && chargePerTick == 0) {
			throw new IllegalArgumentException("A POWERED workstation must draw charge (chargePerTick > 0)");
		}
		if (mode == StationWorkMode.MANUAL && chargePerTick != 0) {
			throw new IllegalArgumentException("A MANUAL workstation is worked by hand and draws no charge");
		}
	}

	public static DynamicWorkstationWork manual(int tier) {
		return new DynamicWorkstationWork(tier, StationWorkMode.MANUAL, 0);
	}

	public static DynamicWorkstationWork powered(int tier, long chargePerTick) {
		return new DynamicWorkstationWork(tier, StationWorkMode.POWERED, chargePerTick);
	}

	public static DynamicWorkstationWork automated(int tier, long chargePerTick) {
		return new DynamicWorkstationWork(tier, StationWorkMode.AUTOMATED, chargePerTick);
	}

	JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("tier", tier);
		json.addProperty("mode", mode.id());
		if (chargePerTick != 0) json.addProperty("chargePerTick", chargePerTick);
		return json;
	}

	static DynamicWorkstationWork fromJson(JsonObject json) {
		for (String key : json.keySet()) {
			if (!key.equals("tier") && !key.equals("mode") && !key.equals("chargePerTick")) {
				throw new IllegalArgumentException("Unknown workstation work field: " + key);
			}
		}
		if (!json.has("tier") || !json.has("mode")) throw new IllegalArgumentException("Workstation work needs tier and mode");
		return new DynamicWorkstationWork(json.get("tier").getAsInt(), StationWorkMode.parse(json.get("mode").getAsString()),
				json.has("chargePerTick") ? json.get("chargePerTick").getAsLong() : 0);
	}
}
