package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/** Which HUD pieces and ability-bar slots a player sees, from what they hold, wear, carry, ride, and were granted. */
public final class AbilityHudModel {
	private AbilityHudModel() {
	}

	/** A piece shows when its content is present in its {@code when} scope, or any ability of that content is granted. */
	public static List<HudPainter.Piece> pieces(AbilityIndex index, AbilityPresence presence, AbilityPlayerState state,
			long now) {
		List<HudPainter.Piece> pieces = new ArrayList<>();
		for (DynamicContentDefinition definition : index.specs()) {
			DynamicAbilitySpec spec = definition.abilities();
			if (spec.hud().isEmpty()) continue;
			boolean granted = anyGranted(definition, state, now);
			for (DynamicHudElement element : spec.hud()) {
				DynamicAbilityScope scope = element.when().resolve(definition.type());
				if (granted || presence.has(definition.name(), scope)) {
					pieces.add(new HudPainter.Piece(definition.name(), element));
				}
			}
		}
		return pieces;
	}

	/** Every usable ability, in key order (key-less ones last), with cooldown and affordability. */
	public static List<HudPainter.AbilitySlot> slots(AbilityIndex index, AbilityPresence presence,
			AbilityPlayerState state, long now, IntFunction<String> keyLabel) {
		List<AbilityIndex.AbilityEntry> active = new ArrayList<>();
		for (AbilityIndex.AbilityEntry entry : index.abilities()) {
			if (AbilityServer.active(entry, presence, state, now)) active.add(entry);
		}
		// By key, and on a shared key in the order the server tries them, so the one a press fires comes first.
		active.sort(java.util.Comparator.<AbilityIndex.AbilityEntry>comparingInt(
						entry -> entry.ability().key() == 0 ? 99 : entry.ability().key())
				.thenComparingInt(entry -> AbilityServer.priority(entry, presence)));
		List<HudPainter.AbilitySlot> slots = new ArrayList<>(active.size());
		for (AbilityIndex.AbilityEntry entry : active) {
			DynamicAbility ability = entry.ability();
			int total = state.cooldownTotal(entry.key());
			int remaining = state.cooldownRemaining(entry.key(), now);
			double cooldown = total <= 0 ? 0 : Math.min(1.0, (double) remaining / total);
			boolean affordable = true;
			for (var cost : ability.costs().entrySet()) {
				String meterKey = DynamicAbilitySpec.qualify(entry.owner().name(), cost.getKey());
				AbilityIndex.MeterEntry meter = index.meter(meterKey);
				if (meter == null || state.meter(meterKey, meter.meter()) + 1.0E-9 < cost.getValue()) affordable = false;
			}
			String label = ability.key() > 0 ? keyLabel.apply(ability.key()) : "";
			slots.add(new HudPainter.AbilitySlot(entry.owner().name(), ability, label, cooldown, affordable));
		}
		return slots;
	}

	private static boolean anyGranted(DynamicContentDefinition definition, AbilityPlayerState state, long now) {
		for (DynamicAbility ability : definition.abilities().abilities()) {
			if (state.granted(definition.name() + ":" + ability.id(), now)) return true;
		}
		return false;
	}
}
