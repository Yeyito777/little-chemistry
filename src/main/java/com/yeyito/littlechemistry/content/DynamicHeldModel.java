package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An optional 3D model an item shows in hands, on the ground, in item frames, on shelves and heads; the inventory keeps
 * the flat 16x16 icon unless {@code guiModel} (like Minecraft's trident and spyglass).
 *
 * <p>The model is a {@link DynamicRig} on one skin, in the icon's own pixel grid: x is the icon column (0..16, left to
 * right), y the icon row (0..16, top to bottom, +Y down like every rig), z the depth with the icon's plane at z 7.5..8.5
 * and smaller z toward the side the inventory shows. A model laid over its icon is therefore placed in every view by
 * the held type's vanilla display transforms exactly where the flat icon would be; {@code display} overrides one view.
 * Bones listed in {@code glowingBones} draw their own cubes at full brightness (cores, flames, screens).</p>
 */
public record DynamicHeldModel(DynamicRig rig, DynamicBlockTexture skin, Map<DynamicHeldView, Display> display,
		boolean guiModel, List<String> glowingBones) {
	public static final int MAX_BONES = 32;
	public static final int MAX_CUBES = 128;
	public static final int MAX_SKIN_SIZE = 128;
	/** Rest-pose geometry must stay inside this pixel range on every axis (a 4-block cube around the icon). */
	public static final float MIN_COORDINATE = -24;
	public static final float MAX_COORDINATE = 40;

	public DynamicHeldModel {
		if (rig == null || skin == null) throw new IllegalArgumentException("A held model needs a rig and its skin");
		if (rig.bones().size() > MAX_BONES) {
			throw new IllegalArgumentException("A held model may have at most " + MAX_BONES + " bones, not "
					+ rig.bones().size());
		}
		if (rig.cubeCount() > MAX_CUBES) {
			throw new IllegalArgumentException("A held model may have at most " + MAX_CUBES + " cubes, not "
					+ rig.cubeCount());
		}
		int width = skin.texture().width();
		int height = skin.texture().height();
		if (width > MAX_SKIN_SIZE || height > MAX_SKIN_SIZE) {
			throw new IllegalArgumentException("A held model skin may be at most " + MAX_SKIN_SIZE + "x" + MAX_SKIN_SIZE
					+ ", not " + width + "x" + height);
		}
		rig.validateForItem(width, height);
		EnumMap<DynamicHeldView, Display> copied = new EnumMap<>(DynamicHeldView.class);
		if (display != null) {
			for (var entry : display.entrySet()) {
				if (entry.getKey() == null || entry.getValue() == null) {
					throw new IllegalArgumentException("Held model display overrides need a view and a transform");
				}
				copied.put(entry.getKey(), entry.getValue());
			}
		}
		display = Collections.unmodifiableMap(copied);
		List<String> glowing = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (String bone : glowingBones == null ? List.<String>of() : glowingBones) {
			if (bone == null || rig.bone(bone) == null) {
				throw new IllegalArgumentException("Glowing bone '" + bone + "' is not a bone of the held model");
			}
			if (seen.add(bone)) glowing.add(bone);
		}
		glowingBones = List.copyOf(glowing);
		float[] bounds = restBounds(rig, width, height);
		for (int axis = 0; axis < 6; axis++) {
			if (bounds[axis] < MIN_COORDINATE - 1e-3F || bounds[axis] > MAX_COORDINATE + 1e-3F) {
				throw new IllegalArgumentException("Held model rest pose spans x " + fmt(bounds[0]) + ".." + fmt(bounds[3])
						+ ", y " + fmt(bounds[1]) + ".." + fmt(bounds[4]) + ", z " + fmt(bounds[2]) + ".." + fmt(bounds[5])
						+ " pixels; keep it within " + fmt(MIN_COORDINATE) + ".." + fmt(MAX_COORDINATE)
						+ " (the 16-pixel icon box is 0..16)");
			}
		}
	}

	public DynamicHeldModel(DynamicRig rig, DynamicBlockTexture skin) {
		this(rig, skin, Map.of(), false, List.of());
	}

	/** Same model with one view's placement replaced (degrees, pixels, scale; hands are the right hand). */
	public DynamicHeldModel withDisplay(DynamicHeldView view, Display transform) {
		EnumMap<DynamicHeldView, Display> next = new EnumMap<>(DynamicHeldView.class);
		next.putAll(display);
		next.put(view, transform);
		return new DynamicHeldModel(rig, skin, next, guiModel, glowingBones);
	}

	/** Same model, drawn in 3D in the inventory too instead of the flat icon. */
	public DynamicHeldModel withGuiModel(boolean value) {
		return new DynamicHeldModel(rig, skin, display, value, glowingBones);
	}

	/** Same model with these bones' own cubes drawn full-bright. */
	public DynamicHeldModel withGlowingBones(String... bones) {
		return new DynamicHeldModel(rig, skin, display, guiModel, List.of(bones));
	}

	/** Rest-pose bounds in icon pixels: min x, y, z then max x, y, z. */
	public static float[] restBounds(DynamicRig rig, int skinWidth, int skinHeight) {
		return DynamicRigMesh.bounds(DynamicRigMesh.bake(DynamicRigPose.compile(rig, DynamicRigSource.ITEM),
				skinWidth, skinHeight));
	}

	public boolean glows() {
		return !glowingBones.isEmpty();
	}

	private static String fmt(float value) {
		return value == (int) value ? Integer.toString((int) value) : String.format(java.util.Locale.ROOT, "%.2f", value);
	}

	/**
	 * One view's placement in Minecraft's item display terms: rotation in degrees (X, Y, Z), translation in pixels
	 * (16 = one block, at most 80), scale per axis (0 < s <= 4). Applied about the icon box's centre.
	 */
	public record Display(float rotationX, float rotationY, float rotationZ, float translationX, float translationY,
			float translationZ, float scaleX, float scaleY, float scaleZ) {
		public Display {
			float[] values = {rotationX, rotationY, rotationZ, translationX, translationY, translationZ, scaleX, scaleY,
					scaleZ};
			for (float value : values) {
				if (!Float.isFinite(value)) throw new IllegalArgumentException("Held display values must be finite");
			}
			if (Math.abs(rotationX) > 360 || Math.abs(rotationY) > 360 || Math.abs(rotationZ) > 360) {
				throw new IllegalArgumentException("Held display rotation is degrees within +/-360");
			}
			if (Math.abs(translationX) > 80 || Math.abs(translationY) > 80 || Math.abs(translationZ) > 80) {
				throw new IllegalArgumentException("Held display translation is pixels within +/-80");
			}
			if (scaleX <= 0 || scaleY <= 0 || scaleZ <= 0 || scaleX > 4 || scaleY > 4 || scaleZ > 4) {
				throw new IllegalArgumentException("Held display scale must be above 0 and at most 4");
			}
		}

		public Display(float rotationX, float rotationY, float rotationZ, float translationX, float translationY,
				float translationZ, float scale) {
			this(rotationX, rotationY, rotationZ, translationX, translationY, translationZ, scale, scale, scale);
		}

		float[] values() {
			return new float[] {rotationX, rotationY, rotationZ, translationX, translationY, translationZ,
					scaleX, scaleY, scaleZ};
		}
	}
}
