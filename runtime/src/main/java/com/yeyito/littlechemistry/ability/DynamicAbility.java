package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A named action a player triggers: its own key ({@code key} 1-4 picks the default, Little Chemistry ability slot
 * keys Z/H/J/K; 0 = none; players rebind or unbind every ability on its own), right-clicking the item
 * ({@code onUse}), or behavior calling {@code Abilities.activate}. The server checks
 * {@code scope}, the cooldown and every meter cost, then calls {@code AbilityBehavior.activateAbility}; only when that
 * returns true are the costs paid and the cooldown started. {@code icon} (up to 32x32) replaces the content's icon in
 * the ability bar.
 *
 * <p>Costs name meters: {@code "mana"} for this content's own, {@code "<content>:<id>"} for another invention's.</p>
 */
public record DynamicAbility(String id, String name, String description, int key, boolean onUse, int cooldownTicks,
		Map<String, Double> costs, DynamicAbilityScope scope, DynamicTextureSpec icon) {
	public static final int KEY_SLOTS = 4;
	public static final int MAX_COOLDOWN_TICKS = 20 * 60 * 60;
	public static final int MAX_COSTS = 4;

	public DynamicAbility {
		DynamicAbilitySpec.requireId(id, "Ability");
		name = DynamicAbilitySpec.label(name, "Ability '" + id + "' name");
		description = description == null ? "" : description.strip();
		if (description.length() > 120) ValidationProblems.report("Ability '" + id + "' description is over 120 characters");
		if (key < 0 || key > KEY_SLOTS) ValidationProblems.report("Ability '" + id + "' key must be 0 (none) or 1-" + KEY_SLOTS);
		if (cooldownTicks < 0 || cooldownTicks > MAX_COOLDOWN_TICKS) {
			ValidationProblems.report("Ability '" + id + "' cooldownTicks must be 0.." + MAX_COOLDOWN_TICKS);
		}
		costs = costs == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(costs));
		if (costs.size() > MAX_COSTS) ValidationProblems.report("Ability '" + id + "' has more than " + MAX_COSTS + " costs");
		for (var cost : costs.entrySet()) {
			DynamicAbilitySpec.requireReference(cost.getKey(), "Ability '" + id + "' cost meter");
			if (cost.getValue() == null || !Double.isFinite(cost.getValue()) || cost.getValue() < 0) {
				ValidationProblems.report("Ability '" + id + "' cost of '" + cost.getKey() + "' must be a finite amount >= 0");
			}
		}
		scope = scope == null ? DynamicAbilityScope.NATURAL : scope;
		if (icon != null && (icon.width() > 32 || icon.height() > 32)) {
			ValidationProblems.report("Ability '" + id + "' icon is at most 32x32");
		}
	}

	/** An ability with no key, cost, or cooldown yet; usable in the content's natural scope. */
	public static DynamicAbility of(String id, String name) {
		return new DynamicAbility(id, name, "", 0, false, 0, Map.of(), DynamicAbilityScope.NATURAL, null);
	}

	/** Its default key: Little Chemistry ability slot 1-4 (Z, H, J, K); players can rebind each ability. */
	public DynamicAbility withKey(int slot) {
		return new DynamicAbility(id, name, description, slot, onUse, cooldownTicks, costs, scope, icon);
	}

	/** Right-clicking with this item triggers it (ordinary items only; no UseAirBehavior then). */
	public DynamicAbility withUse() {
		return new DynamicAbility(id, name, description, key, true, cooldownTicks, costs, scope, icon);
	}

	public DynamicAbility withCooldown(int ticks) {
		return new DynamicAbility(id, name, description, key, onUse, ticks, costs, scope, icon);
	}

	/** Adds a meter cost, paid only when the ability fires. */
	public DynamicAbility withCost(String meter, double amount) {
		Map<String, Double> next = new LinkedHashMap<>(costs);
		next.put(meter, amount);
		return new DynamicAbility(id, name, description, key, onUse, cooldownTicks, next, scope, icon);
	}

	public DynamicAbility withScope(DynamicAbilityScope value) {
		return new DynamicAbility(id, name, description, key, onUse, cooldownTicks, costs, value, icon);
	}

	public DynamicAbility withIcon(DynamicTextureSpec value) {
		return new DynamicAbility(id, name, description, key, onUse, cooldownTicks, costs, scope, value);
	}

	public DynamicAbility withDescription(String value) {
		return new DynamicAbility(id, name, value, key, onUse, cooldownTicks, costs, scope, icon);
	}
}
