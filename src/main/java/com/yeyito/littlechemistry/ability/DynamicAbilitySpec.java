package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Abilities, meters, and HUD pieces one invention declares (see {@code reference/contracts/abilities.md}). Attach with
 * {@code GeneratedContentBuilder.abilities(...)}:
 *
 * <pre>{@code
 * DynamicAbilitySpec.create()
 *     .meter(DynamicMeter.of("mana", "Mana", 0, 100).withInitial(100).withRegen(4).withRegenDelay(40))
 *     .ability(DynamicAbility.of("fireball", "Fireball").withKey(1).withUse().withCooldown(30).withCost("mana", 25))
 *     .hud(DynamicHudElement.bar("meter:mana").withColor(0xFF3A7BFF).withLabel("Mana {meter:mana}"))
 * }</pre>
 */
public record DynamicAbilitySpec(List<DynamicMeter> meters, List<DynamicAbility> abilities, List<DynamicHudElement> hud) {
	public static final int MAX_METERS = 8;
	public static final int MAX_ABILITIES = 8;
	public static final int MAX_HUD = 12;
	private static final String ID = "[a-z][a-z0-9_]{0,31}";

	public DynamicAbilitySpec {
		meters = meters == null ? List.of() : List.copyOf(meters);
		abilities = abilities == null ? List.of() : List.copyOf(abilities);
		hud = hud == null ? List.of() : List.copyOf(hud);
		if (meters.size() > MAX_METERS) ValidationProblems.report("At most " + MAX_METERS + " meters per content");
		if (abilities.size() > MAX_ABILITIES) ValidationProblems.report("At most " + MAX_ABILITIES + " abilities per content");
		if (hud.size() > MAX_HUD) ValidationProblems.report("At most " + MAX_HUD + " HUD elements per content");
		Set<String> ids = new HashSet<>();
		for (DynamicMeter meter : meters) {
			if (!ids.add(meter.id())) ValidationProblems.report("Meter id '" + meter.id() + "' is declared twice");
		}
		ids.clear();
		for (DynamicAbility ability : abilities) {
			if (!ids.add(ability.id())) ValidationProblems.report("Ability id '" + ability.id() + "' is declared twice");
		}
	}

	/** Cross-checks own references (costs and bindings name declared meters and abilities); call once complete. */
	public DynamicAbilitySpec validate() {
		Set<String> ownMeters = new HashSet<>();
		meters.forEach(meter -> ownMeters.add(meter.id()));
		Set<String> ownAbilities = new HashSet<>();
		abilities.forEach(ability -> ownAbilities.add(ability.id()));
		for (String meter : referencedMeters(abilities, hud)) {
			if (meter.indexOf(':') < 0 && !ownMeters.contains(meter)) {
				ValidationProblems.report("Meter '" + meter + "' is used but not declared; declare it with "
						+ "DynamicMeter.of or name another content's meter as <content>:" + meter);
			}
		}
		for (String ability : referencedAbilities(hud)) {
			if (ability.indexOf(':') < 0 && !ownAbilities.contains(ability)) {
				ValidationProblems.report("cooldown:" + ability + " names no ability of this content");
			}
		}
		return this;
	}

	public static DynamicAbilitySpec create() {
		return new DynamicAbilitySpec(List.of(), List.of(), List.of());
	}

	public DynamicAbilitySpec meter(DynamicMeter value) {
		return new DynamicAbilitySpec(append(meters, value), abilities, hud);
	}

	public DynamicAbilitySpec ability(DynamicAbility value) {
		return new DynamicAbilitySpec(meters, append(abilities, value), hud);
	}

	public DynamicAbilitySpec hud(DynamicHudElement value) {
		return new DynamicAbilitySpec(meters, abilities, append(hud, value));
	}

	public boolean isEmpty() {
		return meters.isEmpty() && abilities.isEmpty() && hud.isEmpty();
	}

	public DynamicMeter findMeter(String id) {
		for (DynamicMeter meter : meters) if (meter.id().equals(id)) return meter;
		return null;
	}

	public DynamicAbility findAbility(String id) {
		for (DynamicAbility ability : abilities) if (ability.id().equals(id)) return ability;
		return null;
	}

	/** Every meter reference (own unqualified or {@code content:id}) used by costs and HUD bindings. */
	public Set<String> referencedMeters() {
		return referencedMeters(abilities, hud);
	}

	/** Every content name other than {@code owner} that a cost or binding names. */
	public Set<String> referencedContent() {
		Set<String> names = new LinkedHashSet<>();
		for (String reference : referencedMeters()) if (reference.indexOf(':') > 0) names.add(owner(reference));
		for (String reference : referencedAbilities(hud)) if (reference.indexOf(':') > 0) names.add(owner(reference));
		return names;
	}

	/** Checks qualified references against the world's other content ({@code lookup} returns null when absent). */
	public void validateReferences(Function<String, DynamicAbilitySpec> lookup) {
		for (String reference : referencedMeters()) {
			if (reference.indexOf(':') < 0) continue;
			DynamicAbilitySpec other = lookup.apply(owner(reference));
			if (other == null || other.findMeter(local(reference)) == null) {
				ValidationProblems.report("Meter '" + reference + "' does not exist in this world");
			}
		}
		for (String reference : referencedAbilities(hud)) {
			if (reference.indexOf(':') < 0) continue;
			DynamicAbilitySpec other = lookup.apply(owner(reference));
			if (other == null || other.findAbility(local(reference)) == null) {
				ValidationProblems.report("Ability '" + reference + "' does not exist in this world");
			}
		}
	}

	/** Texture specs this spec draws (ability icons, HUD textures and icons). */
	public List<DynamicTextureSpec> textures() {
		List<DynamicTextureSpec> textures = new ArrayList<>();
		for (DynamicAbility ability : abilities) if (ability.icon() != null) textures.add(ability.icon());
		for (DynamicHudElement element : hud) {
			if (element.texture() != null) textures.add(element.texture());
			if (element.icon() != null) textures.add(element.icon());
		}
		return textures;
	}

	private static Set<String> referencedMeters(List<DynamicAbility> abilities, List<DynamicHudElement> hud) {
		Set<String> references = new LinkedHashSet<>();
		for (DynamicAbility ability : abilities) references.addAll(ability.costs().keySet());
		for (HudBinding binding : bindings(hud)) if (binding.namesMeter()) references.add(binding.argument());
		return references;
	}

	private static Set<String> referencedAbilities(List<DynamicHudElement> hud) {
		Set<String> references = new LinkedHashSet<>();
		for (HudBinding binding : bindings(hud)) {
			if (binding.source() == HudBinding.Source.COOLDOWN) references.add(binding.argument());
		}
		return references;
	}

	/** Every well-formed binding in the HUD (malformed ones were already reported). */
	static List<HudBinding> bindings(List<DynamicHudElement> hud) {
		List<HudBinding> bindings = new ArrayList<>();
		for (DynamicHudElement element : hud) {
			try {
				HudBinding binding = element.binding();
				if (binding != null) bindings.add(binding);
				for (HudBinding.Placeholder placeholder : HudBinding.placeholders(element.label())) {
					bindings.add(placeholder.binding());
				}
			} catch (IllegalArgumentException alreadyReported) {
				// Reported when the element was built.
			}
		}
		return bindings;
	}

	public static String owner(String qualified) {
		return qualified.substring(0, qualified.indexOf(':'));
	}

	public static String local(String reference) {
		int colon = reference.indexOf(':');
		return colon < 0 ? reference : reference.substring(colon + 1);
	}

	/** {@code owner:local} for an unqualified reference; qualified ones are returned as they are. */
	public static String qualify(String owner, String reference) {
		return reference.indexOf(':') < 0 ? owner + ":" + reference : reference;
	}

	static void requireId(String id, String subject) {
		if (id == null || !id.matches(ID)) {
			throw new IllegalArgumentException(subject + " id '" + id + "' must match " + ID);
		}
	}

	static void requireReference(String reference, String subject) {
		if (reference == null || !HudBinding.REFERENCE.matcher(reference).matches()) {
			ValidationProblems.report(subject + " '" + reference + "' must be an id like mana or other_content:mana");
		}
	}

	static String label(String value, String subject) {
		String stripped = value == null ? "" : value.strip();
		if (stripped.isEmpty()) ValidationProblems.report(subject + " is required");
		if (stripped.length() > 32) ValidationProblems.report(subject + " is over 32 characters");
		if (stripped.chars().anyMatch(Character::isISOControl)) ValidationProblems.report(subject + " has control characters");
		return stripped;
	}

	private static <T> List<T> append(List<T> list, T value) {
		List<T> next = new ArrayList<>(list);
		next.add(value);
		return next;
	}
}
