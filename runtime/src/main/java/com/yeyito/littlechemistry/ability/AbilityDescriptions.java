package com.yeyito.littlechemistry.ability;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;

/** A compact summary of a content's abilities and meters for recipe snapshots (qualified ids other content can use). */
public final class AbilityDescriptions {
	private AbilityDescriptions() {
	}

	public static JsonObject describe(DynamicContentDefinition definition) {
		DynamicAbilitySpec spec = definition.abilities();
		JsonObject result = new JsonObject();
		JsonArray meters = new JsonArray();
		for (DynamicMeter meter : spec.meters()) {
			meters.add(definition.name() + ":" + meter.id() + " \"" + meter.label() + "\" " + HudBinding.format(meter.min(), -1)
					+ ".." + HudBinding.format(meter.max(), -1) + (meter.regenPerSecond() == 0 ? ""
					: ", regen " + HudBinding.format(meter.regenPerSecond(), -1) + "/s"));
		}
		if (!meters.isEmpty()) result.add("meters", meters);
		JsonArray abilities = new JsonArray();
		for (DynamicAbility ability : spec.abilities()) {
			StringBuilder line = new StringBuilder(definition.name() + ":" + ability.id() + " \"" + ability.name() + "\"");
			if (ability.key() > 0) line.append(", default key ").append(ability.key());
			if (ability.onUse()) line.append(", on use");
			if (ability.cooldownTicks() > 0) line.append(", cooldown ").append(ability.cooldownTicks()).append(" ticks");
			ability.costs().forEach((meter, amount) -> line.append(", costs ").append(HudBinding.format(amount, -1))
					.append(' ').append(meter));
			line.append(", ").append(ability.scope().resolve(definition.type()).serializedName());
			abilities.add(line.toString());
		}
		if (!abilities.isEmpty()) result.add("abilities", abilities);
		result.addProperty("hudPieces", spec.hud().size());
		return result;
	}
}
