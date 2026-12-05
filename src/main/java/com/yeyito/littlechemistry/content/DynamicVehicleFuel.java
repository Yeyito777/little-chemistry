package com.yeyito.littlechemistry.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Engine energy for a vehicle. The engine burns {@code burnPerSecond} at full demand (throttle, or any driving key) and
 * stops pushing when empty; using a listed item on the vehicle adds its energy. Keys are registered item IDs,
 * {@code little_chemistry:<name>} for generated content (e.g. an invented fuel canister), or item tags such as
 * {@code #minecraft:logs} (kept in {@code tags}); an exact id wins over a tag, and the first matching tag counts.
 */
public record DynamicVehicleFuel(double capacity, double burnPerSecond, Map<Identifier, Double> items,
		Map<Identifier, Double> tags) {
	public DynamicVehicleFuel {
		if (!Double.isFinite(capacity) || capacity <= 0.0 || capacity > 1_000_000.0) {
			throw new IllegalArgumentException("Vehicle fuel capacity must be between 0 and 1000000");
		}
		if (!Double.isFinite(burnPerSecond) || burnPerSecond < 0.0 || burnPerSecond > capacity) {
			throw new IllegalArgumentException("Vehicle fuel burnPerSecond must be between 0 and the capacity");
		}
		items = copy(items);
		tags = copy(tags);
		if (items.size() + tags.size() > 16) throw new IllegalArgumentException("Vehicles accept at most 16 fuel items");
	}

	public DynamicVehicleFuel(double capacity, double burnPerSecond, Map<Identifier, Double> items) {
		this(capacity, burnPerSecond, items, Map.of());
	}

	private static Map<Identifier, Double> copy(Map<Identifier, Double> source) {
		Map<Identifier, Double> copy = new LinkedHashMap<>();
		if (source != null) {
			source.forEach((item, energy) -> {
				if (item == null || energy == null || !Double.isFinite(energy) || energy <= 0.0) {
					throw new IllegalArgumentException("Vehicle fuel items need a positive energy value");
				}
				copy.put(item, energy);
			});
		}
		return java.util.Collections.unmodifiableMap(copy);
	}

	/** Whether a fuel key names generated content rather than a registered item. */
	public static boolean generated(Identifier item) {
		return com.yeyito.littlechemistry.LittleChemistry.MOD_ID.equals(item.getNamespace());
	}

	/** Energy one item of {@code stack} adds, or null when it is not this vehicle's fuel. */
	public Double energyFor(ItemStack stack) {
		if (stack.isEmpty()) return null;
		DynamicContentDefinition content = DynamicContentObjects.definition(stack);
		if (content != null) return items.get(com.yeyito.littlechemistry.LittleChemistry.id(content.name()));
		Identifier registered = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (generated(registered)) return null;
		Double exact = items.get(registered);
		if (exact != null) return exact;
		for (Map.Entry<Identifier, Double> tag : tags.entrySet()) {
			if (stack.is(TagKey.create(Registries.ITEM, tag.getKey()))) return tag.getValue();
		}
		return null;
	}

	/** Keys are item ids, {@code little_chemistry:<name>}, or {@code #namespace:tag}. */
	public static DynamicVehicleFuel of(double capacity, double burnPerSecond, Map<String, Double> items) {
		Map<Identifier, Double> parsed = new LinkedHashMap<>();
		Map<Identifier, Double> tags = new LinkedHashMap<>();
		if (items != null) {
			items.forEach((item, energy) -> {
				boolean tag = item != null && item.startsWith("#");
				Identifier id = item == null ? null : Identifier.tryParse(tag ? item.substring(1) : item);
				if (id == null) throw new IllegalArgumentException("Invalid vehicle fuel item id: " + item);
				(tag ? tags : parsed).put(id, energy);
			});
		}
		return new DynamicVehicleFuel(capacity, burnPerSecond, parsed, tags);
	}
}
