package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Engine energy for a vehicle. The engine burns {@code burnPerSecond} at full demand (throttle, or any driving key) and
 * stops pushing when empty; using a listed item on the vehicle adds its energy. Items are registered item IDs or
 * {@code little_chemistry:<name>} for generated content (e.g. an invented fuel canister).
 */
public record DynamicVehicleFuel(double capacity, double burnPerSecond, Map<Identifier, Double> items) {
	public DynamicVehicleFuel {
		if (!Double.isFinite(capacity) || capacity <= 0.0 || capacity > 1_000_000.0) {
			throw new IllegalArgumentException("Vehicle fuel capacity must be between 0 and 1000000");
		}
		if (!Double.isFinite(burnPerSecond) || burnPerSecond < 0.0 || burnPerSecond > capacity) {
			throw new IllegalArgumentException("Vehicle fuel burnPerSecond must be between 0 and the capacity");
		}
		Map<Identifier, Double> copy = new LinkedHashMap<>();
		if (items != null) {
			items.forEach((item, energy) -> {
				if (item == null || energy == null || !Double.isFinite(energy) || energy <= 0.0) {
					throw new IllegalArgumentException("Vehicle fuel items need a positive energy value");
				}
				copy.put(item, energy);
			});
		}
		if (copy.size() > 16) throw new IllegalArgumentException("Vehicles accept at most 16 fuel items");
		items = Map.copyOf(copy);
	}

	/** Whether a fuel key names generated content rather than a registered item. */
	public static boolean generated(Identifier item) {
		return com.yeyito.littlechemistry.LittleChemistry.MOD_ID.equals(item.getNamespace());
	}

	/** Energy one item of {@code stack} adds, or null when it is not this vehicle's fuel. */
	public Double energyFor(net.minecraft.world.item.ItemStack stack) {
		if (stack.isEmpty()) return null;
		DynamicContentDefinition content = DynamicContentObjects.definition(stack);
		if (content != null) return items.get(com.yeyito.littlechemistry.LittleChemistry.id(content.name()));
		Identifier registered = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
		return generated(registered) ? null : items.get(registered);
	}

	public static DynamicVehicleFuel of(double capacity, double burnPerSecond, Map<String, Double> items) {
		Map<Identifier, Double> parsed = new LinkedHashMap<>();
		if (items != null) {
			items.forEach((item, energy) -> {
				Identifier id = Identifier.tryParse(item);
				if (id == null) throw new IllegalArgumentException("Invalid vehicle fuel item id: " + item);
				parsed.put(id, energy);
			});
		}
		return new DynamicVehicleFuel(capacity, burnPerSecond, parsed);
	}
}
