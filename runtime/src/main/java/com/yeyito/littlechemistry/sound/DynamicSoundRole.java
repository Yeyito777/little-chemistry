package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.content.DynamicContentType;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Where the engine plays a content's sound by itself, replacing the vanilla sound it would otherwise use. A role is
 * optional: behavior code can always play any sound through {@link DynamicSounds}.
 */
public enum DynamicSoundRole {
	BLOCK_PLACE("block.place", false, "placed", DynamicContentType.BLOCK),
	BLOCK_BREAK("block.break", false, "broken", DynamicContentType.BLOCK),
	BLOCK_STEP("block.step", false, "walked on", DynamicContentType.BLOCK),
	BLOCK_HIT("block.hit", false, "being mined (each hit)", DynamicContentType.BLOCK),
	BLOCK_LOOP("block.loop", true, "continuously from every placed block (optionally only while `when` holds)",
			DynamicContentType.BLOCK),
	ENTITY_AMBIENT("entity.ambient", false, "at the entity's ambient interval (calls, idle noises)",
			DynamicContentType.ENTITY),
	ENTITY_HURT("entity.hurt", false, "when hurt (vehicles: when hit)", DynamicContentType.ENTITY),
	ENTITY_DEATH("entity.death", false, "on death (vehicles: when broken)", DynamicContentType.ENTITY),
	ENTITY_STEP("entity.step", false, "for each footstep", DynamicContentType.ENTITY),
	ENTITY_LOOP("entity.loop", true, "continuously from the living entity (optionally only while a rig state `when` "
			+ "is non-zero)", DynamicContentType.ENTITY),
	VEHICLE_ENGINE("vehicle.engine", true, "as the running engine of a vehicle; pitch and volume follow its speed and "
			+ "throttle", DynamicContentType.ENTITY),
	ITEM_USE("item.use", false, "when the item is used (right click) successfully", DynamicContentType.ITEM,
			DynamicContentType.ARMOR),
	ITEM_HELD("item.held", true, "continuously while a player holds the item (`when`: \"using\" plays only while it "
			+ "is being used)", DynamicContentType.ITEM),
	FLUID_FILL("fluid.fill", false, "when a bucket picks up this fluid", DynamicContentType.ITEM),
	FLUID_EMPTY("fluid.empty", false, "when the bucket pours this fluid", DynamicContentType.ITEM),
	FLUID_AMBIENT("fluid.ambient", false, "occasionally from placed source blocks of this fluid",
			DynamicContentType.ITEM),
	JUKEBOX("jukebox", false, "as the item's song when it is put in a jukebox (a music disc; up to 180 s)",
			DynamicContentType.ITEM);

	private final String serializedName;
	private final boolean loop;
	private final String description;
	private final DynamicContentType[] types;

	DynamicSoundRole(String serializedName, boolean loop, String description, DynamicContentType... types) {
		this.serializedName = serializedName;
		this.loop = loop;
		this.description = description;
		this.types = types;
	}

	public String serializedName() {
		return serializedName;
	}

	/** Roles that play a sustained sound need a {@code "loop": true} recipe. */
	public boolean requiresLoop() {
		return loop;
	}

	public String description() {
		return description;
	}

	public boolean appliesTo(DynamicContentType type) {
		for (DynamicContentType allowed : types) if (allowed == type) return true;
		return false;
	}

	public String kinds() {
		return Arrays.stream(types).map(DynamicContentType::serializedName).collect(Collectors.joining("/"));
	}

	public static DynamicSoundRole parse(String value) {
		for (DynamicSoundRole role : values()) {
			if (role.serializedName.equals(value)) return role;
		}
		throw new IllegalArgumentException("Unknown sound role \"" + value + "\"; use one of "
				+ Arrays.stream(values()).map(DynamicSoundRole::serializedName).collect(Collectors.joining(", ")));
	}

	@Override
	public String toString() {
		return serializedName.toLowerCase(Locale.ROOT);
	}
}
