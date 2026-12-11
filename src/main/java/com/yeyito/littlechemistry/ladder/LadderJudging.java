package com.yeyito.littlechemistry.ladder;

import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.crafting.judge.JudgeHooks;
import com.yeyito.littlechemistry.crafting.judge.JudgeRequest;
import com.yeyito.littlechemistry.crafting.judge.Judgement;
import com.yeyito.littlechemistry.crafting.judge.Requirement;
import com.yeyito.littlechemistry.station.CraftingDepth;
import com.yeyito.littlechemistry.station.StationLadder;
import com.yeyito.littlechemistry.station.StationProfile;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * The station ladder in the judge: every request carries its station's tier, mode, depth cap, the inputs' depths and
 * the ladder; every verdict is held to the cap (before the judge is asked, a new item too deep for the station is
 * refused with the station it needs; afterwards, a grant or build above the cap is turned into that refusal).
 */
final class LadderJudging {
	private LadderJudging() {
	}

	static void register() {
		JudgeHooks.stationContext((level, pos, stationKey, inputs) -> {
			if (StationLadder.profile(stationKey).isEmpty()) return null;
			JsonObject context = StationLadder.judgeContext(stationKey, inputs);
			JsonObject station = context.remove("station").getAsJsonObject();
			// The judge names the station itself; the ladder adds what it knows about it and the inputs.
			station.remove("key");
			station.remove("name");
			station.add("craftingDepth", context);
			return station;
		});
		JudgeHooks.verdictFilter(LadderJudging::filter);
	}

	static @Nullable Judgement filter(JudgeRequest request, @Nullable Judgement proposed) {
		Optional<StationProfile> found = StationLadder.profile(request.stationKey());
		if (found.isEmpty()) return proposed;
		StationProfile station = found.get();
		if (proposed == null) return tooDeep(station, CraftingDepth.forNewItem(request.inputs()));
		return switch (proposed.verdict()) {
			case REFUSE -> proposed;
			case BUILD -> orElse(tooDeep(station, CraftingDepth.forNewItem(request.inputs())), proposed);
			case GRANT -> {
				String key = CraftingDepth.outputKey(proposed.item());
				Identifier id = key == null ? null : Identifier.tryParse(key);
				yield id == null ? proposed : orElse(tooDeep(station, CraftingDepth.of(id)), proposed);
			}
		};
	}

	private static Judgement orElse(@Nullable Judgement refusal, Judgement proposed) {
		return refusal != null ? refusal : proposed;
	}

	/** The refusal for a result {@code depth} crafts deep at that station, naming the station it needs; or null. */
	private static @Nullable Judgement tooDeep(StationProfile station, int depth) {
		Optional<String> reason = StationLadder.refusal(station, depth);
		if (reason.isEmpty()) return null;
		List<Requirement> needs = StationLadder.lowestFor(depth)
				.map(next -> List.of(Requirement.station(next.name(), next.key().contains(":") ? next.key() : null)))
				.orElse(List.of());
		return Judgement.refuse(reason.get(), needs);
	}
}
