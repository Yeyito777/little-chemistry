package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Declarative, world-persistent native mechanics for a generated carrier mob or vehicle. */
public record DynamicEntityProperties(
		DynamicEntityMovement movement,
		DynamicEntityDisposition disposition,
		float width,
		float height,
		float eyeHeight,
		double maxHealth,
		double movementSpeed,
		double attackDamage,
		double armor,
		double knockbackResistance,
		double followRange,
		int experienceReward,
		boolean fireImmune,
		Identifier ambientSound,
		Identifier hurtSound,
		Identifier deathSound,
		List<DynamicEntityDrop> drops,
		@Nullable DynamicVehicleSpec vehicle
) {
	public DynamicEntityProperties {
		if (movement == null || disposition == null) {
			throw new IllegalArgumentException("Entity movement and disposition are required");
		}
		if (!Float.isFinite(width) || width < 0.1F || width > 8.0F
				|| !Float.isFinite(height) || height < 0.1F || height > 8.0F
				|| !Float.isFinite(eyeHeight) || eyeHeight < 0.0F || eyeHeight > height) {
			throw new IllegalArgumentException("Entity dimensions are invalid");
		}
		requireRange(maxHealth, 1.0, 1024.0, "maxHealth");
		requireRange(movementSpeed, 0.0, 2.0, "movementSpeed");
		requireRange(attackDamage, 0.0, 2048.0, "attackDamage");
		requireRange(armor, 0.0, 30.0, "armor");
		requireRange(knockbackResistance, 0.0, 1.0, "knockbackResistance");
		requireRange(followRange, 1.0, 128.0, "followRange");
		if (experienceReward < 0 || experienceReward > 10_000) {
			throw new IllegalArgumentException("experienceReward must be between 0 and 10000");
		}
		if (ambientSound == null || hurtSound == null || deathSound == null) {
			throw new IllegalArgumentException("Entity sounds are required");
		}
		drops = List.copyOf(drops == null ? List.of() : drops);
		if (drops.size() > 16) throw new IllegalArgumentException("Entities may define at most 16 drops");
		if ((movement == DynamicEntityMovement.VEHICLE) != (vehicle != null)) {
			throw new IllegalArgumentException("Vehicle movement and a DynamicVehicleSpec go together");
		}
		if (vehicle != null && disposition == DynamicEntityDisposition.HOSTILE) {
			throw new IllegalArgumentException("Vehicles cannot be hostile");
		}
	}

	/** Creature or monster without vehicle handling. */
	public DynamicEntityProperties(DynamicEntityMovement movement, DynamicEntityDisposition disposition, float width,
			float height, float eyeHeight, double maxHealth, double movementSpeed, double attackDamage, double armor,
			double knockbackResistance, double followRange, int experienceReward, boolean fireImmune,
			Identifier ambientSound, Identifier hurtSound, Identifier deathSound, List<DynamicEntityDrop> drops) {
		this(movement, disposition, width, height, eyeHeight, maxHealth, movementSpeed, attackDamage, armor,
				knockbackResistance, followRange, experienceReward, fireImmune, ambientSound, hurtSound, deathSound,
				drops, null);
	}

	/**
	 * A ridden vehicle: no AI, no attack, no despawn. {@code engineSound} plays while the engine works; the hurt and
	 * break sounds play when it is hit and destroyed. Breaking it drops its own item.
	 */
	public static DynamicEntityProperties vehicle(float width, float height, double maxHealth, double armor,
			boolean fireImmune, Identifier engineSound, Identifier hurtSound, Identifier breakSound,
			DynamicVehicleSpec handling) {
		return new DynamicEntityProperties(DynamicEntityMovement.VEHICLE, DynamicEntityDisposition.PASSIVE, width,
				height, Math.min(height, 1.0F), maxHealth, 0.0, 0.0, armor, 1.0, 1.0, 0, fireImmune, engineSound,
				hurtSound, breakSound, List.of(), handling);
	}

	private static void requireRange(double value, double minimum, double maximum, String name) {
		if (!Double.isFinite(value) || value < minimum || value > maximum) {
			throw new IllegalArgumentException(name + " must be between " + minimum + " and " + maximum);
		}
	}
}
