package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicWorkstationWork;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.station.StationLadder;
import com.yeyito.littlechemistry.station.StationProfile;
import com.yeyito.littlechemistry.station.StationWorkMode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** A workstation's place on the station ladder: tier, mode, cap, and the work each depth of result takes. */
final class StationWorkPreview {
	private static final int WIDTH = 420;
	private static final int ROW = 22;

	private StationWorkPreview() {
	}

	static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		if (content.workstation() == null) return List.of();
		DynamicWorkstationWork work = content.workstation().work();
		int tier = work == null ? -1 : work.tier();
		StationProfile base = tier < 0 ? null : StationLadder.tierProfile(tier).orElse(null);
		String placement = work == null
				? "no withWork: the game's default tier applies and the workstation keeps its own timing"
				: "tier " + tier + " " + work.mode().id()
						+ (work.chargePerTick() > 0 ? ", " + work.chargePerTick() + " charge/tick while working" : "")
						+ (base == null ? "" : ", the " + base.name() + "'s cap ("
						+ (base.cap().isPresent() ? base.depthCap() + " deep" : "none") + ") and speed");
		int cap = base == null ? 6 : Math.min(base.cap().orElse(6), 8);
		PreviewImage image = new PreviewImage(WIDTH, 40 + ROW * Math.max(1, cap), 0x2A2A2A);
		image.label(placement.length() > 60 ? placement.substring(0, 60) : placement, 8, 8);
		StringBuilder times = new StringBuilder();
		if (work != null && base != null) {
			StationProfile profile = new StationProfile("preview", "preview", tier, work.mode(), base.depthCap(),
					base.speed(), work.chargePerTick(), false);
			for (int depth = 1; depth <= cap; depth++) {
				int ticks = StationLadder.workTicks(profile, depth);
				int y = 32 + (depth - 1) * ROW;
				image.label("DEPTH " + depth, 8, y + 4);
				int bar = Math.min(WIDTH - 140, Math.max(2, ticks / 2));
				image.fill(90, y + 4, bar, 10, work.mode() == StationWorkMode.MANUAL ? 0xC09040 : 0x50A0D0);
				image.label(ticks + " T", 96 + bar, y + 4);
				times.append(depth == 1 ? "" : ", ").append(depth).append(" deep: ").append(ticks).append(" ticks");
			}
		}
		image.writePng(directory.resolve("station.png"));
		String description = "the workstation on the station ladder: " + placement
				+ (times.isEmpty() ? "" : ". Work per craft by the result's depth: " + times
				+ (work.mode() == StationWorkMode.MANUAL ? " of a player cranking in its screen"
						: work.chargePerTick() > 0 ? " while its buffer pays the charge" : " on its own"))
				+ ". The first craft of a freshly invented recipe is free.";
		return List.of(new ContentPreview.Sheet("station.png", description));
	}
}
