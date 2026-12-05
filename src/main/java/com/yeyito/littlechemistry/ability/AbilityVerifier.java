package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** {@code verify} checks for a generated content's abilities, meters, and HUD pieces. */
public final class AbilityVerifier {
	private AbilityVerifier() {
	}

	public static void validate(GeneratedContentSpec generated, String behaviorSource, DynamicContentType type,
			String ownName) throws IOException {
		DynamicAbilitySpec spec = generated.abilities();
		boolean callback = DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.ABILITY);
		if (spec == null) {
			if (callback) {
				ValidationProblems.report("GeneratedBehaviorImpl implements AbilityBehavior but the factory declares no "
						+ "abilities; attach a DynamicAbilitySpec with GeneratedContentBuilder.abilities(...)");
			}
			return;
		}
		if (!spec.abilities().isEmpty() && !callback) {
			ValidationProblems.report("Declared abilities need GeneratedBehaviorImpl to implement "
					+ "com.yeyito.littlechemistry.behavior.AbilityBehavior (activateAbility)");
		}
		if (spec.abilities().isEmpty() && callback) {
			ValidationProblems.report("GeneratedBehaviorImpl implements AbilityBehavior but no ability is declared");
		}
		spec.validateReferences(name -> {
			DynamicContentDefinition other = DynamicContentCatalog.find(name);
			if (other == null && name.equals(ownName)) return spec;
			return other == null ? null : other.abilities();
		});
		Map<Integer, String> keys = new HashMap<>();
		for (DynamicAbility ability : spec.abilities()) {
			checkScope(ability.scope(), type, "Ability '" + ability.id() + "'");
			if (ability.key() > 0) {
				String other = keys.putIfAbsent(ability.key(), ability.id());
				if (other != null) {
					ValidationProblems.report("Abilities '" + other + "' and '" + ability.id() + "' share key "
							+ ability.key() + "; give each its own key");
				}
			}
			if (ability.onUse()) {
				if (type != DynamicContentType.ITEM || generated.item() == null) {
					ValidationProblems.report("Ability '" + ability.id() + "' uses withUse(), which only items have");
				} else if (generated.storage() != null || generated.fluid() != null
						|| generated.item().heldType().isNativeProjectileWeapon() || generated.item().food() != null) {
					ValidationProblems.report("Ability '" + ability.id() + "' uses withUse(), but using this item "
							+ "already opens storage, empties a fluid, draws a bow, or eats; bind the ability to a key");
				}
				if (generated.components() != null
						&& generated.components().sets(com.yeyito.littlechemistry.content.DynamicContentObjects.USE)) {
					ValidationProblems.report("Ability '" + ability.id() + "' uses withUse(), but the item also has the "
							+ "hold-to-use component; keep one: drop withUse() or bind the ability to a key");
				}
				if (DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_AIR)) {
					ValidationProblems.report("Ability '" + ability.id() + "' uses withUse(); right-click is then the "
							+ "ability's, so do not also implement UseAirBehavior");
				}
			}
		}
		for (DynamicHudElement element : spec.hud()) {
			checkScope(element.when(), type, "HUD " + element.kind().serializedName());
		}
		for (DynamicTextureSpec texture : spec.textures()) {
			texture.renderPng();
			int visible = 0;
			for (int argb : texture.argb()) if ((argb >>> 24) != 0) visible++;
			if (visible == 0) ValidationProblems.report("A HUD or ability texture is fully transparent");
		}
	}

	private static void checkScope(DynamicAbilityScope scope, DynamicContentType type, String subject) {
		switch (scope) {
			case WORN -> {
				if (type != DynamicContentType.ARMOR) ValidationProblems.report(subject + " uses WORN, which only armor has");
			}
			case RIDING -> {
				if (type != DynamicContentType.ENTITY) {
					ValidationProblems.report(subject + " uses RIDING, which only generated entities (mounts, vehicles) have");
				}
			}
			case HELD -> {
				if (type == DynamicContentType.ENTITY) {
					ValidationProblems.report(subject + " uses HELD on an entity; entities give abilities while RIDING");
				}
			}
			default -> {
			}
		}
	}
}
