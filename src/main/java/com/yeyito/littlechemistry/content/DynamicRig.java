package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A vanilla-style bone hierarchy on one shared skin, with declarative animation. Coordinates are vanilla entity model
 * pixels (16 = 1 block): +Y is down, the model's front faces -Z, +X is the model's left, and for entities y=24 is the
 * ground under the root. Models render at true scale, independent of the entity's hitbox.
 */
public record DynamicRig(List<DynamicRigBone> bones, List<DynamicRigAnimation> animations, List<String> states) {
	public static final int MAX_BONES = 64;
	public static final int MAX_CUBES = 256;
	public static final int MAX_ANIMATIONS = 128;
	public static final int MAX_STATES = 16;

	public DynamicRig {
		bones = List.copyOf(bones == null ? List.of() : bones);
		animations = List.copyOf(animations == null ? List.of() : animations);
		states = List.copyOf(states == null ? List.of() : states);
		if (bones.isEmpty() || bones.size() > MAX_BONES) {
			throw new IllegalArgumentException("A rig needs 1-" + MAX_BONES + " bones, not " + bones.size());
		}
		int cubes = bones.stream().mapToInt(bone -> bone.cubes().size()).sum();
		if (cubes == 0) throw new IllegalArgumentException("A rig needs at least one cube");
		if (cubes > MAX_CUBES) throw new IllegalArgumentException("A rig may have at most " + MAX_CUBES + " cubes, not " + cubes);
		if (animations.size() > MAX_ANIMATIONS) {
			throw new IllegalArgumentException("A rig may have at most " + MAX_ANIMATIONS + " animation channels");
		}
		if (states.size() > MAX_STATES) throw new IllegalArgumentException("A rig may declare at most " + MAX_STATES + " states");
		Set<String> stateNames = new HashSet<>();
		for (String state : states) {
			if (state == null || !state.matches("[a-z][a-z0-9_]{0,31}") || !stateNames.add(state)) {
				throw new IllegalArgumentException("Rig state '" + state + "' must be a unique lowercase identifier");
			}
		}
		Map<String, DynamicRigBone> byId = new HashMap<>();
		for (DynamicRigBone bone : bones) {
			if (byId.put(bone.id(), bone) != null) throw new IllegalArgumentException("Duplicate bone ID: " + bone.id());
		}
		for (DynamicRigBone bone : bones) {
			Set<String> seen = new HashSet<>();
			for (DynamicRigBone cursor = bone; cursor != null && cursor.parent() != null; cursor = byId.get(cursor.parent())) {
				if (!seen.add(cursor.id())) throw new IllegalArgumentException("Bone parent cycle through '" + bone.id() + "'");
			}
		}
		Set<String> channels = new HashSet<>();
		SourceTable all = new SourceTable(java.util.EnumSet.allOf(DynamicRigSource.class), states);
		for (DynamicRigAnimation animation : animations) {
			if (!byId.containsKey(animation.bone())) {
				throw new IllegalArgumentException("Animation refers to unknown bone '" + animation.bone() + "'");
			}
			if (!channels.add(animation.bone() + "." + animation.target())) {
				throw new IllegalArgumentException("Bone '" + animation.bone() + "' has more than one "
						+ animation.target().serializedName() + " channel; combine them in one expression");
			}
			for (int axis = 0; axis < 3; axis++) {
				if (animation.axis(axis) != null) all.parse(animation.axis(axis));
			}
		}
	}

	public DynamicRig(List<DynamicRigBone> bones) {
		this(bones, List.of(), List.of());
	}

	public int cubeCount() {
		return bones.stream().mapToInt(bone -> bone.cubes().size()).sum();
	}

	public DynamicRigBone bone(String id) {
		for (DynamicRigBone bone : bones) if (bone.id().equals(id)) return bone;
		return null;
	}

	/** Parents before children, otherwise in declaration order. */
	public List<DynamicRigBone> topologicalBones() {
		Map<String, DynamicRigBone> byId = new LinkedHashMap<>();
		for (DynamicRigBone bone : bones) byId.put(bone.id(), bone);
		List<DynamicRigBone> ordered = new ArrayList<>(bones.size());
		Set<String> placed = new HashSet<>();
		for (DynamicRigBone bone : bones) place(bone, byId, placed, ordered);
		return ordered;
	}

	private static void place(DynamicRigBone bone, Map<String, DynamicRigBone> byId, Set<String> placed,
			List<DynamicRigBone> ordered) {
		if (placed.contains(bone.id())) return;
		DynamicRigBone parent = bone.parent() == null ? null : byId.get(bone.parent());
		if (parent != null) place(parent, byId, placed, ordered);
		placed.add(bone.id());
		ordered.add(bone);
	}

	/** Entity rigs: every bone hangs off the model root or another bone. */
	public void validateForEntity(int textureWidth, int textureHeight) {
		for (DynamicRigBone bone : bones) {
			if (bone.parent() != null && bone(bone.parent()) == null) {
				throw new IllegalArgumentException("Bone '" + bone.id() + "' has unknown parent '" + bone.parent()
						+ "'; use null for the model root");
			}
		}
		validateContents(textureWidth, textureHeight, DynamicRigSource.ENTITY);
	}

	/** Armor rigs: top-level bones attach to a humanoid anchor the slot animates, e.g. {@code body} for a jetpack. */
	public void validateForArmor(DynamicArmorSlot slot, int textureWidth, int textureHeight) {
		if (!states.isEmpty()) throw new IllegalArgumentException("Armor rigs cannot declare states");
		for (DynamicRigBone bone : bones) {
			if (bone.parent() != null && bone(bone.parent()) != null) continue;
			DynamicArmorAnchor anchor = bone.parent() == null ? null : anchorOrNull(bone.parent());
			if (anchor == null || !anchor.isAvailableTo(slot)) {
				throw new IllegalArgumentException("Top-level armor bone '" + bone.id() + "' must name a "
						+ slot.serializedName() + " anchor as parent (" + anchorNames(slot) + "), not " + bone.parent());
			}
		}
		validateContents(textureWidth, textureHeight, DynamicRigSource.ARMOR);
	}

	/**
	 * Player-form add-ons: top-level bones hang from any of the six player parts ({@code head}, {@code body}, arms,
	 * legs) and animations read {@link DynamicRigSource#PLAYER}.
	 */
	public void validateForPlayer(int textureWidth, int textureHeight) {
		for (DynamicRigBone bone : bones) {
			if (bone.parent() != null && bone(bone.parent()) != null) continue;
			if (bone.parent() == null || anchorOrNull(bone.parent()) == null) {
				throw new IllegalArgumentException("Top-level add-on bone '" + bone.id() + "' must name the player part it "
						+ "follows as parent (head, body, right_arm, left_arm, right_leg, left_leg), not " + bone.parent());
			}
		}
		validateContents(textureWidth, textureHeight, DynamicRigSource.PLAYER);
	}

	/** Held-item rigs: every bone hangs off the model root or another bone; animations read {@link DynamicRigSource#ITEM}. */
	public void validateForItem(int textureWidth, int textureHeight) {
		for (DynamicRigBone bone : bones) {
			if (bone.parent() != null && bone(bone.parent()) == null) {
				throw new IllegalArgumentException("Bone '" + bone.id() + "' has unknown parent '" + bone.parent()
						+ "'; use null for the model root");
			}
		}
		validateContents(textureWidth, textureHeight, DynamicRigSource.ITEM);
	}

	private void validateContents(int textureWidth, int textureHeight, Set<DynamicRigSource> allowed) {
		for (DynamicRigBone bone : bones) {
			for (int index = 0; index < bone.cubes().size(); index++) {
				bone.cubes().get(index).requireFits(textureWidth, textureHeight,
						"Bone '" + bone.id() + "' cube " + index);
			}
		}
		SourceTable table = new SourceTable(allowed, states);
		for (DynamicRigAnimation animation : animations) {
			for (int axis = 0; axis < 3; axis++) {
				if (animation.axis(axis) != null) table.parse(animation.axis(axis));
			}
		}
	}

	/** Placed-block rigs: every bone hangs off the model root or another bone; animations read {@link DynamicRigSource#BLOCK}. */
	public void validateForBlock(int textureWidth, int textureHeight) {
		for (DynamicRigBone bone : bones) {
			if (bone.parent() != null && bone(bone.parent()) == null) {
				throw new IllegalArgumentException("Bone '" + bone.id() + "' has unknown parent '" + bone.parent()
						+ "'; use null for the model root");
			}
		}
		validateContents(textureWidth, textureHeight, DynamicRigSource.BLOCK);
	}

	public static DynamicArmorAnchor anchorOrNull(String name) {
		for (DynamicArmorAnchor anchor : DynamicArmorAnchor.values()) {
			if (anchor.serializedName().equals(name)) return anchor;
		}
		return null;
	}

	private static String anchorNames(DynamicArmorSlot slot) {
		List<String> names = new ArrayList<>();
		for (DynamicArmorAnchor anchor : DynamicArmorAnchor.values()) {
			if (anchor.isAvailableTo(slot)) names.add(anchor.serializedName());
		}
		return String.join(", ", names);
	}

	/** Resolves source and {@code state.<name>} identifiers to pose slots, naming the valid ones on failure. */
	public record SourceTable(Set<DynamicRigSource> allowed, List<String> states) implements DynamicRigExpression.SourceResolver {
		@Override
		public int index(String name) {
			if (name.startsWith(DynamicRigSource.STATE_PREFIX)) {
				int state = states.indexOf(name.substring(DynamicRigSource.STATE_PREFIX.length()));
				return state < 0 ? -1 : DynamicRigSource.COUNT + state;
			}
			if (name.startsWith(DynamicRigSource.SPIN_PREFIX) && DynamicRigSource.integrates(allowed)) {
				int state = states.indexOf(name.substring(DynamicRigSource.SPIN_PREFIX.length()));
				return state < 0 ? -1 : DynamicRigSource.COUNT + states.size() + state;
			}
			DynamicRigSource source = DynamicRigSource.find(name);
			return source != null && allowed.contains(source) ? source.slot() : -1;
		}

		public DynamicRigExpression parse(String expression) {
			try {
				return DynamicRigExpression.parse(expression, this);
			} catch (IllegalArgumentException invalid) {
				String declared = states.isEmpty() ? "" : ", " + DynamicRigSource.STATE_PREFIX
						+ String.join(", " + DynamicRigSource.STATE_PREFIX, states);
				if (!states.isEmpty() && DynamicRigSource.integrates(allowed)) {
					declared += ", " + DynamicRigSource.SPIN_PREFIX
							+ String.join(", " + DynamicRigSource.SPIN_PREFIX, states);
				}
				throw new IllegalArgumentException(invalid.getMessage() + " (sources: "
						+ DynamicRigSource.names(allowed) + declared + ")", invalid);
			}
		}
	}
}
