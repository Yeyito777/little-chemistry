package com.yeyito.littlechemistry.content;

/**
 * The body a transformed player takes. Exactly one of: {@code entity}, a vanilla or generated entity type id
 * ({@code minecraft:slime}, {@code little_chemistry:<entity content name>}) drawn with that entity's own renderer and
 * animation; or {@code model}, an inline rig ({@link DynamicEntityModel#rig}) animated with the entity sources.
 *
 * <p>{@code width}, {@code height} and {@code eyeHeight} are the hitbox and camera height in blocks before the form's
 * scale; 0 takes them from the entity type (eye at 85% of the height when it has no eye height of its own). An inline
 * model needs an explicit width and height.</p>
 */
public record DynamicPlayerShape(String entity, DynamicEntityModel model, float width, float height, float eyeHeight) {
	public static final float MIN_SIZE = 0.1F;
	public static final float MAX_SIZE = 8.0F;

	public DynamicPlayerShape {
		entity = entity == null || entity.isBlank() ? null : entity.strip();
		if ((entity == null) == (model == null)) {
			throw new IllegalArgumentException("A player shape needs exactly one of an entity type id or an inline rig model");
		}
		if (entity != null) {
			if (!entity.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
				throw new IllegalArgumentException("Shape entity '" + entity + "' must be a namespaced entity type id such as "
						+ "minecraft:slime or little_chemistry:<generated entity name>");
			}
			if (entity.equals("minecraft:player")) throw new IllegalArgumentException("A player shape cannot be a player");
		}
		if (model != null && !model.usesRig()) {
			throw new IllegalArgumentException("An inline shape model must be a rig: DynamicEntityModel.rig(rig, skin)");
		}
		if (!Float.isFinite(width) || !Float.isFinite(height) || !Float.isFinite(eyeHeight)) {
			throw new IllegalArgumentException("Shape dimensions must be finite");
		}
		if (model != null && (width <= 0 || height <= 0)) {
			throw new IllegalArgumentException("An inline shape model needs its hitbox width and height in blocks");
		}
		if (width != 0 && (width < MIN_SIZE || width > MAX_SIZE) || height != 0 && (height < MIN_SIZE || height > MAX_SIZE)) {
			throw new IllegalArgumentException("Shape width and height are blocks within " + MIN_SIZE + ".." + MAX_SIZE
					+ " (0 = the entity type's own)");
		}
		if (eyeHeight < 0 || eyeHeight > MAX_SIZE || height > 0 && eyeHeight > height) {
			throw new IllegalArgumentException("Shape eye height must be 0 (85% of the height) or within the height");
		}
	}

	/** A vanilla or generated entity's look and, unless given, its hitbox. */
	public static DynamicPlayerShape entity(String entityTypeId) {
		return new DynamicPlayerShape(entityTypeId, null, 0, 0, 0);
	}

	/** An inline rig body with its hitbox in blocks. */
	public static DynamicPlayerShape model(DynamicEntityModel model, float width, float height) {
		return new DynamicPlayerShape(null, model, width, height, 0);
	}

	public DynamicPlayerShape withSize(float width, float height, float eyeHeight) {
		return new DynamicPlayerShape(entity, model, width, height, eyeHeight);
	}

	/** True when {@code entity} names a generated entity rather than a registry type. */
	public boolean generatedEntity() {
		return entity != null && entity.startsWith("little_chemistry:");
	}

	public String generatedEntityName() {
		return generatedEntity() ? entity.substring("little_chemistry:".length()) : null;
	}
}
