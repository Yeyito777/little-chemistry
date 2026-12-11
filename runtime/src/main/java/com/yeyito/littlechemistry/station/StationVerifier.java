package com.yeyito.littlechemistry.station;

import com.yeyito.littlechemistry.content.DynamicWorkstationWork;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.transport.DynamicPortMode;
import com.yeyito.littlechemistry.transport.DynamicTransportMedium;
import com.yeyito.littlechemistry.transport.DynamicTransportPort;
import com.yeyito.littlechemistry.transport.DynamicTransportSpec;

import java.util.List;

/** {@code verify} checks for a workstation's place on the station ladder. */
public final class StationVerifier {
	private StationVerifier() {
	}

	public static void validate(GeneratedContentSpec generated) {
		if (generated.workstation() == null || generated.workstation().work() == null) return;
		DynamicWorkstationWork work = generated.workstation().work();
		List<StationProfile> ladder = StationLadder.ladder();
		if (!ladder.isEmpty()) {
			int top = ladder.get(ladder.size() - 1).tier();
			if (work.tier() > top) {
				ValidationProblems.report("Workstation work tier " + work.tier() + " is above this game's top station tier "
						+ top + " (" + ladder.get(ladder.size() - 1).name() + "); pick 0-" + top);
			}
		}
		if (work.chargePerTick() > 0) {
			DynamicTransportSpec transport = generated.transport();
			boolean fed = transport != null && transport.energy() != null && transport.energy().maxInput() > 0
					&& transport.ports().stream().anyMatch(StationVerifier::takesCharge);
			if (!fed) {
				ValidationProblems.report("A " + work.mode().id() + " workstation drawing " + work.chargePerTick()
						+ " charge per tick needs an energy buffer it can be charged through: "
						+ "builder.transport(DynamicTransportSpec.machine(DynamicEnergyBuffer.of(capacity, maxInput > 0, 0), null, "
						+ "DynamicTransportPort.of(DynamicTransportMedium.ENERGY, DynamicPortSide.ALL, DynamicPortMode.IN))) "
						+ "(see reference/contracts/transport.md), with capacity of at least 20 ticks of its draw");
			} else if (transport.energy().capacity() < work.chargePerTick() * 20) {
				ValidationProblems.report("The energy buffer (" + transport.energy().capacity() + ") should hold at least "
						+ "20 ticks of the workstation's draw (" + work.chargePerTick() * 20 + ")");
			}
		}
	}

	private static boolean takesCharge(DynamicTransportPort port) {
		return port.medium() == DynamicTransportMedium.ENERGY
				&& (port.mode() == DynamicPortMode.IN || port.mode() == DynamicPortMode.BOTH);
	}

	/** The contract text describing the host's ladder, or empty when the host has none. */
	public static String contractText() {
		List<StationProfile> ladder = StationLadder.ladder();
		if (ladder.isEmpty()) return "";
		StringBuilder text = new StringBuilder("""

				## Station ladder: tier and work mode

				This game's crafting stations form a ladder. An item's crafting depth counts crafts from vanilla items (a
				first invention is 1 deep, one made from it 2, ...), and each station makes things only up to its cap:
				""");
		for (StationProfile profile : ladder) {
			text.append("- tier ").append(profile.tier()).append(": ").append(profile.name()).append(", ")
					.append(profile.mode().id());
			if (profile.chargePerTick() > 0) text.append(" (").append(profile.chargePerTick()).append(" charge/tick)");
			text.append(", up to ").append(profile.cap().isPresent() ? profile.depthCap() + " deep" : "any depth")
					.append(profile.speed() != 1 ? ", " + trim(profile.speed()) + "x speed" : "").append('\n');
		}
		text.append("""

				Put the workstation on the ladder with `spec.withWork(DynamicWorkstationWork.manual(tier))`,
				`.powered(tier, chargePerTick)` or `.automated(tier, chargePerTick)`; its tier gives it that tier's cap and
				speed. Pick the tier its build earns: hand tools and stone or wood benches (a quern, a mortar, a potter's wheel)
				are tier 0; electric or precision machines tier 1-2; self-running factories the top tier; never above the
				station tier its own recipe needed plus one. Pick the mode its concept implies: MANUAL when a person works it
				(players hold a crank in its screen), POWERED when it runs on electricity (give it an energy buffer and an
				ENERGY IN port, `transport.md`), AUTOMATED when it works alone fed by hoppers or pipes (charge optional).
				The engine then times every craft (deeper results take longer, higher tiers are faster), refuses results
				deeper than its cap, and lets `tryCompleteRecipe()` succeed only once that work is done: do not add your own
				craft timer for it; call `tryCompleteRecipe()` from `workstationTick` whenever inputs are ready. Without
				`withWork` it gets the default tier and keeps its own timing.
				""");
		return text.toString();
	}

	private static String trim(double value) {
		return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
	}
}
