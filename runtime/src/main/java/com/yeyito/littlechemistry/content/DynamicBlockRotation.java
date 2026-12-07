package com.yeyito.littlechemistry.content;

/**
 * How placement turns a block's model (authored standing on the floor with its front to the north).
 * <ul>
 * <li>{@code NONE}: never turned.</li>
 * <li>{@code FACING}: turned about the vertical so its front faces the player (on a wall: faces out of the wall).</li>
 * <li>{@code AXIS}: laid along the clicked face's axis like a log or pillar; its model's up runs along that axis.</li>
 * <li>{@code ATTACHED}: its bottom turns onto the support like a button or lever: upright on a floor, upside down under
 * a ceiling, bottom against a wall with its front pointing up; on floors and ceilings its front faces the player.</li>
 * </ul>
 */
public enum DynamicBlockRotation {
	NONE("none"),
	FACING("facing"),
	AXIS("axis"),
	ATTACHED("attached");

	private final String serializedName;

	DynamicBlockRotation(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	/** Whether the model tilts off upright for walls and ceilings. */
	public boolean tilts() {
		return this == AXIS || this == ATTACHED;
	}

	public static DynamicBlockRotation parse(String value) {
		for (DynamicBlockRotation rotation : values()) if (rotation.serializedName.equals(value)) return rotation;
		throw new IllegalArgumentException("Unknown block rotation: " + value + " (none, facing, axis, attached)");
	}
}
