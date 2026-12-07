package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * How a piece of content changes the player who holds, uses, wears, or is granted it: a {@link DynamicPlayerPose} on
 * the player's own body and first-person hands, body add-ons (a {@link DynamicRig} whose top-level bones hang from the
 * player's parts, on its own skin), a {@link DynamicPlayerShape} transformation, a size {@code scale}, gliding and
 * flight, and attribute modifiers. Every client derives the active forms from synced equipment and the player's synced
 * form data, so other players see the same thing; transformations change the real hitbox, eye height and camera.
 */
public record DynamicPlayerForm(
		Set<DynamicPlayerTrigger> triggers,
		DynamicPlayerPose pose,
		DynamicRig addOns,
		DynamicBlockTexture addOnSkin,
		List<String> glowingBones,
		DynamicPlayerShape shape,
		float scale,
		boolean glide,
		boolean fly,
		float flySpeed,
		List<Attribute> attributes
) {
	public static final int MAX_ADDON_BONES = 32;
	public static final int MAX_ADDON_CUBES = 128;
	public static final int MAX_SKIN_SIZE = 128;
	public static final int MAX_ATTRIBUTES = 8;
	public static final float MIN_SCALE = 0.1F;
	public static final float MAX_SCALE = 8.0F;

	public enum Operation {
		ADD_VALUE, ADD_MULTIPLIED_BASE, ADD_MULTIPLIED_TOTAL;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Operation parse(String value) {
			for (Operation operation : values()) if (operation.serializedName().equals(value)) return operation;
			throw new IllegalArgumentException("Attribute operation must be add_value, add_multiplied_base or "
					+ "add_multiplied_total, not: " + value);
		}
	}

	/** One attribute modifier while the form is on, e.g. {@code minecraft:movement_speed}, ADD_MULTIPLIED_BASE, 0.3. */
	public record Attribute(String attribute, Operation operation, double amount) {
		public Attribute {
			if (attribute == null || !attribute.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
				throw new IllegalArgumentException("Attribute '" + attribute + "' must be a namespaced id such as "
						+ "minecraft:movement_speed");
			}
			if (operation == null) throw new IllegalArgumentException("Attribute " + attribute + " needs an operation");
			if (!Double.isFinite(amount) || Math.abs(amount) > 1024) {
				throw new IllegalArgumentException("Attribute " + attribute + " amount must be finite within +/-1024");
			}
		}
	}

	public DynamicPlayerForm {
		triggers = triggers == null || triggers.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(triggers));
		glowingBones = List.copyOf(glowingBones == null ? List.of() : glowingBones);
		attributes = List.copyOf(attributes == null ? List.of() : attributes);
		if (triggers.isEmpty()) {
			throw new IllegalArgumentException("A player form needs at least one trigger (held, main_hand, using, worn, granted)");
		}
		if (!Float.isFinite(scale) || scale < MIN_SCALE || scale > MAX_SCALE) {
			throw new IllegalArgumentException("Player form scale must be within " + MIN_SCALE + ".." + MAX_SCALE + " (1 = normal)");
		}
		if (!Float.isFinite(flySpeed) || flySpeed < 0 || flySpeed > 1) {
			throw new IllegalArgumentException("Fly speed must be within 0..1 (0 keeps vanilla's 0.05)");
		}
		if (flySpeed > 0 && !fly) throw new IllegalArgumentException("Fly speed needs fly");
		if ((addOns == null) != (addOnSkin == null)) {
			throw new IllegalArgumentException("Body add-ons need both a rig and its skin");
		}
		if (addOns != null) {
			if (addOns.bones().size() > MAX_ADDON_BONES) {
				throw new IllegalArgumentException("Body add-ons may have at most " + MAX_ADDON_BONES + " bones, not "
						+ addOns.bones().size());
			}
			if (addOns.cubeCount() > MAX_ADDON_CUBES) {
				throw new IllegalArgumentException("Body add-ons may have at most " + MAX_ADDON_CUBES + " cubes, not "
						+ addOns.cubeCount());
			}
			int width = addOnSkin.texture().width();
			int height = addOnSkin.texture().height();
			if (width > MAX_SKIN_SIZE || height > MAX_SKIN_SIZE) {
				throw new IllegalArgumentException("The add-on skin may be at most " + MAX_SKIN_SIZE + "x" + MAX_SKIN_SIZE
						+ ", not " + width + "x" + height);
			}
			addOns.validateForPlayer(width, height);
		}
		Set<String> seen = new HashSet<>();
		for (String bone : glowingBones) {
			if (addOns == null || bone == null || addOns.bone(bone) == null) {
				throw new IllegalArgumentException("Glowing bone '" + bone + "' is not a bone of the body add-ons");
			}
			if (!seen.add(bone)) throw new IllegalArgumentException("Glowing bone '" + bone + "' is listed twice");
		}
		if (attributes.size() > MAX_ATTRIBUTES) {
			throw new IllegalArgumentException("A player form may change at most " + MAX_ATTRIBUTES + " attributes");
		}
		Set<String> attributeIds = new HashSet<>();
		for (Attribute attribute : attributes) {
			if (!attributeIds.add(attribute.attribute())) {
				throw new IllegalArgumentException("Attribute " + attribute.attribute() + " is modified twice; combine them");
			}
			if (attribute.attribute().equals("minecraft:scale")) {
				throw new IllegalArgumentException("Use the form's scale instead of a minecraft:scale modifier");
			}
		}
		if (states().size() > DynamicRig.MAX_STATES) {
			throw new IllegalArgumentException("A player form may use at most " + DynamicRig.MAX_STATES
					+ " distinct states across its pose and add-ons, not " + states().size());
		}
	}

	/** A form that is on while any of {@code triggers} holds; chain {@code with...} to say what it changes. */
	public static DynamicPlayerForm when(DynamicPlayerTrigger... triggers) {
		return new DynamicPlayerForm(Set.of(triggers), null, null, null, List.of(), null, 1, false, false, 0, List.of());
	}

	public DynamicPlayerForm withPose(DynamicPlayerPose value) {
		return new DynamicPlayerForm(triggers, value, addOns, addOnSkin, glowingBones, shape, scale, glide, fly, flySpeed,
				attributes);
	}

	/** Body add-ons: a rig whose top-level bones name the player part they follow as parent, on {@code skin}. */
	public DynamicPlayerForm withAddOns(DynamicRig rig, DynamicBlockTexture skin) {
		return new DynamicPlayerForm(triggers, pose, rig, skin, glowingBones, shape, scale, glide, fly, flySpeed,
				attributes);
	}

	public DynamicPlayerForm withGlowingBones(String... bones) {
		return new DynamicPlayerForm(triggers, pose, addOns, addOnSkin, List.of(bones), shape, scale, glide, fly,
				flySpeed, attributes);
	}

	public DynamicPlayerForm withShape(DynamicPlayerShape value) {
		return new DynamicPlayerForm(triggers, pose, addOns, addOnSkin, glowingBones, value, scale, glide, fly, flySpeed,
				attributes);
	}

	/** Uniform size (0.1..8): hitbox, eye height, camera distance, step height and model all follow. */
	public DynamicPlayerForm withScale(float value) {
		return new DynamicPlayerForm(triggers, pose, addOns, addOnSkin, glowingBones, shape, value, glide, fly, flySpeed,
				attributes);
	}

	/** Elytra-style gliding without an elytra: jump in mid-air to start. */
	public DynamicPlayerForm withGlide(boolean value) {
		return new DynamicPlayerForm(triggers, pose, addOns, addOnSkin, glowingBones, shape, scale, value, fly, flySpeed,
				attributes);
	}

	/** Creative-style flight (double-tap jump); {@code speed} 0 keeps vanilla's 0.05. */
	public DynamicPlayerForm withFly(boolean value, float speed) {
		return new DynamicPlayerForm(triggers, pose, addOns, addOnSkin, glowingBones, shape, scale, glide, value,
				value ? speed : 0, attributes);
	}

	public DynamicPlayerForm withAttribute(String attribute, Operation operation, double amount) {
		List<Attribute> next = new ArrayList<>(attributes);
		next.add(new Attribute(attribute, operation, amount));
		return new DynamicPlayerForm(triggers, pose, addOns, addOnSkin, glowingBones, shape, scale, glide, fly, flySpeed,
				next);
	}

	/** Every {@code state.<name>} the pose and add-ons read, in first-declared order. */
	public List<String> states() {
		Set<String> names = new LinkedHashSet<>();
		if (pose != null) names.addAll(pose.states());
		if (addOns != null) names.addAll(addOns.states());
		return List.copyOf(names);
	}

	/** Textures this form needs on clients: the add-on skin and an inline shape model's skin. */
	public List<DynamicBlockTexture> textures() {
		List<DynamicBlockTexture> textures = new ArrayList<>(2);
		if (addOnSkin != null) textures.add(addOnSkin);
		if (shape != null && shape.model() != null) textures.addAll(shape.model().textures());
		return List.copyOf(textures);
	}

	/** Content-level checks: the triggers can hold for this kind of content, and the form changes something. */
	public void validateFor(DynamicContentType type) {
		if (pose == null && addOns == null && shape == null && scale == 1 && !glide && !fly && attributes.isEmpty()) {
			throw new IllegalArgumentException("A player form must change something: a pose, add-ons, a shape, scale, "
					+ "glide, fly, or attributes");
		}
		for (DynamicPlayerTrigger trigger : triggers) {
			if (!trigger.appliesTo(type)) {
				throw new IllegalArgumentException("Player form trigger " + trigger.serializedName() + " never holds for "
						+ type.serializedName() + " content; " + type.serializedName() + " forms use "
						+ validTriggers(type));
			}
		}
	}

	private static String validTriggers(DynamicContentType type) {
		List<String> names = new ArrayList<>();
		for (DynamicPlayerTrigger trigger : DynamicPlayerTrigger.values()) {
			if (trigger.appliesTo(type)) names.add(trigger.serializedName());
		}
		return String.join(", ", names);
	}

	/** True when the form changes the hitbox (a shape or a scale). */
	public boolean changesBody() {
		return shape != null || scale != 1;
	}
}
