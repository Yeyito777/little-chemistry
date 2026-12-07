package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.DynamicEntityMovement;

/**
 * How a mob moves within its movement family. The engine picks the matching move control, navigation, wander goal and
 * pose, so the AI only names the style.
 */
public enum DynamicMovementStyle {
	/** Ground: walks and swims at the surface like most land animals. */
	WALK("walk", DynamicEntityMovement.GROUND),
	/** Flying: hovers in place and drifts (bee, allay, blaze). The flying default. */
	HOVER("hover", DynamicEntityMovement.FLYING),
	/** Flying: flies between perches, lands and walks, falls when it stops flapping (parrot, pigeon, crow). */
	BIRD("bird", DynamicEntityMovement.FLYING),
	/** Flying: erratic fluttering that never settles (bat, moth). */
	BAT("bat", DynamicEntityMovement.FLYING),
	/** Flying: always moving forward, banking in wide circles and swooping at targets (phantom, manta, glider). */
	GLIDE("glide", DynamicEntityMovement.FLYING),
	/** Swimming: water only; flops and dries out on land (fish, eel). */
	FISH("fish", DynamicEntityMovement.SWIMMING),
	/** Swimming: smooth 3D swimming that pitches with its path, stays in water, dries out on land (dolphin, squid, shark). The swimming default. */
	SWIMMER("swimmer", DynamicEntityMovement.SWIMMING),
	/** Swimming: swims in water and walks on land without drying out (axolotl, turtle, crocodile, drowned). */
	AMPHIBIOUS("amphibious", DynamicEntityMovement.SWIMMING);

	private final String serializedName;
	private final DynamicEntityMovement movement;

	DynamicMovementStyle(String serializedName, DynamicEntityMovement movement) {
		this.serializedName = serializedName;
		this.movement = movement;
	}

	public String serializedName() {
		return serializedName;
	}

	/** The movement family this style belongs to. */
	public DynamicEntityMovement movement() {
		return movement;
	}

	public boolean swims() {
		return movement == DynamicEntityMovement.SWIMMING;
	}

	public boolean flies() {
		return movement == DynamicEntityMovement.FLYING;
	}

	/** Out of water it dries out and takes damage like a fish. */
	public boolean driesOut() {
		return this == FISH || this == SWIMMER;
	}

	public static DynamicMovementStyle defaultFor(DynamicEntityMovement movement) {
		return switch (movement) {
			case FLYING -> HOVER;
			case SWIMMING -> SWIMMER;
			default -> WALK;
		};
	}

	public static DynamicMovementStyle parse(String value) {
		for (DynamicMovementStyle style : values()) if (style.serializedName.equals(value)) return style;
		throw new IllegalArgumentException("Unknown movement style: " + value);
	}
}
