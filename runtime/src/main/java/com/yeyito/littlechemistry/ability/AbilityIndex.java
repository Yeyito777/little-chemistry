package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Every declared meter and ability in this process's catalog, rebuilt when the catalog snapshot changes. */
public final class AbilityIndex {
	public record MeterEntry(String key, DynamicContentDefinition owner, DynamicMeter meter) {
	}

	public record AbilityEntry(String key, DynamicContentDefinition owner, DynamicAbility ability, DynamicAbilityScope scope) {
	}

	private static final AbilityIndex EMPTY = new AbilityIndex(List.of());
	private static volatile AbilityIndex current = EMPTY;

	private final List<DynamicContentDefinition> source;
	private final Map<String, MeterEntry> meters = new HashMap<>();
	private final List<MeterEntry> meterList = new ArrayList<>();
	private final Map<String, AbilityEntry> abilities = new HashMap<>();
	private final List<AbilityEntry> abilityList = new ArrayList<>();
	private final List<DynamicContentDefinition> specs = new ArrayList<>();
	private final Map<String, DynamicContentDefinition> owners = new HashMap<>();

	private AbilityIndex(List<DynamicContentDefinition> definitions) {
		this.source = definitions;
		for (DynamicContentDefinition definition : definitions) {
			DynamicAbilitySpec spec = definition.abilities();
			if (spec == null) continue;
			specs.add(definition);
			owners.put(definition.name(), definition);
			for (DynamicMeter meter : spec.meters()) {
				MeterEntry entry = new MeterEntry(definition.name() + ":" + meter.id(), definition, meter);
				meters.put(entry.key(), entry);
				meterList.add(entry);
			}
			for (DynamicAbility ability : spec.abilities()) {
				AbilityEntry entry = new AbilityEntry(definition.name() + ":" + ability.id(), definition, ability,
						ability.scope().resolve(definition.type()));
				abilities.put(entry.key(), entry);
				abilityList.add(entry);
			}
		}
	}

	/** The index of the current catalog (cheap: rebuilt only when the catalog snapshot is replaced). */
	public static AbilityIndex current() {
		List<DynamicContentDefinition> definitions = DynamicContentCatalog.definitions();
		AbilityIndex index = current;
		if (index.source != definitions) {
			index = new AbilityIndex(definitions);
			current = index;
		}
		return index;
	}

	public MeterEntry meter(String key) {
		return meters.get(key);
	}

	public AbilityEntry ability(String key) {
		return abilities.get(key);
	}

	public List<MeterEntry> meters() {
		return meterList;
	}

	public List<AbilityEntry> abilities() {
		return abilityList;
	}

	/** Definitions with an ability spec, in catalog order. */
	public List<DynamicContentDefinition> specs() {
		return specs;
	}

	public DynamicContentDefinition owner(String name) {
		return owners.get(name);
	}

	public boolean isEmpty() {
		return specs.isEmpty();
	}
}
