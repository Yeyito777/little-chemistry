package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;
import com.yeyito.littlechemistry.creature.DynamicBossSpec;
import com.yeyito.littlechemistry.creature.DynamicBreedingSpec;
import com.yeyito.littlechemistry.creature.DynamicCreatureSpec;
import com.yeyito.littlechemistry.creature.DynamicMountSpec;
import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import com.yeyito.littlechemistry.creature.DynamicTamingSpec;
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
		@Nullable DynamicVehicleSpec vehicle,
		/** Movement style, immunities, boss, pet, breeding, and mount mechanics; null when none are used. */
		@Nullable DynamicCreatureSpec creature
) {
	public DynamicEntityProperties {
		if (movement == null || disposition == null) {
			throw new IllegalArgumentException("Entity movement and disposition are required");
		}
		if (creature != null && creature.isEmpty()) creature = null;
		// Up to 16 blocks so a boss can be built before withBoss; verify keeps non-bosses within MAX_SIZE.
		if (!Float.isFinite(width) || width < 0.1F || width > MAX_BOSS_SIZE
				|| !Float.isFinite(height) || height < 0.1F || height > MAX_BOSS_SIZE
				|| !Float.isFinite(eyeHeight) || eyeHeight < 0.0F || eyeHeight > height) {
			throw new IllegalArgumentException("Entity dimensions are invalid (width and height 0.1-8 blocks, 16 for "
					+ "bosses; eyeHeight 0-height)");
		}
		if (creature != null) {
			if (movement == DynamicEntityMovement.VEHICLE) {
				ValidationProblems.report("Vehicles take no creature mechanics; use a mount for a rideable creature");
			}
			if (creature.style() != null && creature.style().movement() != movement) {
				ValidationProblems.report("Movement style " + creature.style().serializedName() + " belongs to "
						+ creature.style().movement().serializedName() + " movement, not " + movement.serializedName());
			}
			if (creature.taming() != null && creature.taming().guards() && disposition == DynamicEntityDisposition.PASSIVE) {
				ValidationProblems.report("A guarding pet must be neutral or hostile (passive mobs never attack)");
			}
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
				drops, null, null);
	}

	/** Largest width or height of an ordinary mob or vehicle, in blocks. */
	public static final float MAX_SIZE = 8.0F;
	/** Largest width or height of a boss ({@link #withBoss}). */
	public static final float MAX_BOSS_SIZE = 16.0F;

	/** Creature, monster, or vehicle without creature mechanics. */
	public DynamicEntityProperties(DynamicEntityMovement movement, DynamicEntityDisposition disposition, float width,
			float height, float eyeHeight, double maxHealth, double movementSpeed, double attackDamage, double armor,
			double knockbackResistance, double followRange, int experienceReward, boolean fireImmune,
			Identifier ambientSound, Identifier hurtSound, Identifier deathSound, List<DynamicEntityDrop> drops,
			@Nullable DynamicVehicleSpec vehicle) {
		this(movement, disposition, width, height, eyeHeight, maxHealth, movementSpeed, attackDamage, armor,
				knockbackResistance, followRange, experienceReward, fireImmune, ambientSound, hurtSound, deathSound,
				drops, vehicle, null);
	}

	/** The creature mechanics, never null ({@link DynamicCreatureSpec#NONE} when unused). */
	public DynamicCreatureSpec creatureSpec() {
		return creature == null ? DynamicCreatureSpec.NONE : creature;
	}

	/** The movement style: the declared one, or the family default (walk, hover, swimmer). */
	public DynamicMovementStyle style() {
		DynamicMovementStyle style = creature == null ? null : creature.style();
		return style != null ? style : DynamicMovementStyle.defaultFor(movement);
	}

	public DynamicEntityProperties withCreature(@Nullable DynamicCreatureSpec value) {
		return new DynamicEntityProperties(movement, disposition, width, height, eyeHeight, maxHealth, movementSpeed,
				attackDamage, armor, knockbackResistance, followRange, experienceReward, fireImmune, ambientSound,
				hurtSound, deathSound, drops, vehicle, value);
	}

	/** Fish/swimmer/amphibious for swimming mobs, hover/bird/bat/glide for flying ones. */
	public DynamicEntityProperties withStyle(DynamicMovementStyle value) {
		return withCreature(creatureSpec().withStyle(value));
	}

	/** Damage type ids or #tags it ignores, e.g. {@code "#minecraft:is_projectile", "minecraft:lightning_bolt"}. */
	public DynamicEntityProperties withImmunities(String... damageTypes) {
		return withCreature(creatureSpec().withImmunities(List.of(damageTypes)));
	}

	public DynamicEntityProperties withBoss(DynamicBossSpec value) {
		return withCreature(creatureSpec().withBoss(value));
	}

	public DynamicEntityProperties withTaming(DynamicTamingSpec value) {
		return withCreature(creatureSpec().withTaming(value));
	}

	public DynamicEntityProperties withBreeding(DynamicBreedingSpec value) {
		return withCreature(creatureSpec().withBreeding(value));
	}

	public DynamicEntityProperties withMount(DynamicMountSpec value) {
		return withCreature(creatureSpec().withMount(value));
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
				hurtSound, breakSound, List.of(), handling, null);
	}

	private static void requireRange(double value, double minimum, double maximum, String name) {
		if (!Double.isFinite(value) || value < minimum || value > maximum) {
			throw new IllegalArgumentException(name + " must be between " + minimum + " and " + maximum);
		}
	}
}
