package com.yeyito.littlechemistry.content;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * One attribute modifier an invented effect applies while active, scaled like vanilla's: the amount is multiplied by
 * (amplifier + 1). {@code attribute} is any registered attribute ({@code scale}, {@code gravity},
 * {@code movement_speed}, {@code minecraft:attack_damage}, a modded one by its full id); {@code operation} is
 * {@code add_value}, {@code add_multiplied_base}, or {@code add_multiplied_total}.
 */
public record DynamicEffectAttribute(String attribute, double amount, String operation) {
	public static final double MAX_AMOUNT = 1024;

	public DynamicEffectAttribute {
		if (attribute == null || attribute.isBlank()) throw new IllegalArgumentException("Effect attribute needs an attribute id");
		attribute = attribute.strip();
		if (!attribute.contains(":")) attribute = "minecraft:" + attribute;
		if (Identifier.tryParse(attribute) == null) throw new IllegalArgumentException("Invalid attribute id: " + attribute);
		if (!Double.isFinite(amount) || Math.abs(amount) > MAX_AMOUNT) {
			throw new IllegalArgumentException("Effect attribute amount must be finite and within +-" + MAX_AMOUNT);
		}
		if (operation == null) operation = "add_value";
		parseOperation(operation);
	}

	/** Checks that the attribute exists in this game; data records stay loadable when a mod is missing. */
	public void requireRegistered() {
		if (holder() == null) {
			throw new IllegalArgumentException("Unknown attribute '" + attribute + "' (see "
					+ "net.minecraft.world.entity.ai.attributes.Attributes, e.g. scale, gravity, movement_speed, "
					+ "attack_damage, armor, max_health, jump_strength, step_height, safe_fall_distance)");
		}
	}

	public Holder<Attribute> holder() {
		Identifier id = Identifier.tryParse(attribute);
		return id == null ? null : BuiltInRegistries.ATTRIBUTE.get(id).orElse(null);
	}

	public AttributeModifier.Operation vanillaOperation() {
		return parseOperation(operation);
	}

	private static AttributeModifier.Operation parseOperation(String value) {
		for (AttributeModifier.Operation candidate : AttributeModifier.Operation.values()) {
			if (candidate.getSerializedName().equals(value)) return candidate;
		}
		throw new IllegalArgumentException("Unknown attribute operation '" + value
				+ "': use add_value, add_multiplied_base, or add_multiplied_total");
	}
}
