package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.station.StationProfile;
import com.yeyito.littlechemistry.station.StationWorkMode;

/**
 * Little Chemistry's hand-made benches above the crafting table: two powered benches and the automated assembler.
 * Numbers are game design: caps (how many crafts deep from vanilla), speed (work time divisor), the charge a working
 * tick draws, and the bench's own buffer.
 */
public enum LadderTier {
	POWERED_WORKBENCH("powered_workbench", "Powered Workbench", 1, StationWorkMode.POWERED, 4, 2, 8, 4_000, 64),
	PRECISION_FABRICATOR("precision_fabricator", "Precision Fabricator", 2, StationWorkMode.POWERED, 6, 4, 24, 12_000, 160),
	ASSEMBLER("assembler", "Assembler", 3, StationWorkMode.AUTOMATED, StationProfile.UNCAPPED, 8, 48, 24_000, 320);

	public final String id;
	public final String displayName;
	public final int tier;
	public final StationWorkMode mode;
	public final int depthCap;
	public final double speed;
	public final long chargePerTick;
	public final long capacity;
	public final long maxInput;

	LadderTier(String id, String displayName, int tier, StationWorkMode mode, int depthCap, double speed,
			long chargePerTick, long capacity, long maxInput) {
		this.id = id;
		this.displayName = displayName;
		this.tier = tier;
		this.mode = mode;
		this.depthCap = depthCap;
		this.speed = speed;
		this.chargePerTick = chargePerTick;
		this.capacity = capacity;
		this.maxInput = maxInput;
	}

	public String key() {
		return "little_chemistry:" + id;
	}

	public StationProfile profile() {
		return new StationProfile(key(), displayName, tier, mode, depthCap, speed, chargePerTick, true);
	}

	public boolean automated() {
		return mode == StationWorkMode.AUTOMATED;
	}
}
