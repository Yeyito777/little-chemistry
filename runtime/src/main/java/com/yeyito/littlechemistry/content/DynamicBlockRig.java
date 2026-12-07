package com.yeyito.littlechemistry.content;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moving parts of a placed block: a {@link DynamicRig} on one of the block model's textures ({@code skin}), drawn by the
 * block's renderer next to the static elements (which stay the cheap part) and by its item.
 *
 * <p>Rig space is the entity rig's, standing in the block's cell and facing the block's front (north as authored):
 * the cell spans x -8..8, y 0..16 and z -8..8 pixels, with y measured downward from the cell's top (16 is the floor),
 * +x toward the west and -z toward the front. A rig point (x, y, z) therefore sits at block-element point
 * (8 - x, 16 - y, 8 + z). Multi-cell assemblies anchor the rig at the root cell, drawn once for the whole assembly.</p>
 *
 * <p>Animations read {@link DynamicRigSource#BLOCK} plus {@code state.<name>} (the block's generated state of that name,
 * as a number; true is 1) and {@code spin.<name>}. {@code ease} gives a state's transition time in seconds: every
 * client moves the shown value smoothly toward a new one instead of snapping.</p>
 */
public record DynamicBlockRig(DynamicRig rig, DynamicBlockTexture skin, Map<String, Float> ease,
		List<String> glowingBones) {
	public static final int MAX_BONES = 32;
	public static final int MAX_CUBES = 128;
	public static final int MAX_SKIN_SIZE = 128;
	public static final float MAX_EASE_SECONDS = 30;
	/** Rest pose may overhang the reserved footprint by this many pixels on every side. */
	public static final float OVERHANG = 16;
	/**
	 * Slack on that limit: a canopy or blade rotated at rest pokes its corners a fraction of a pixel past a box sized to
	 * the limit (market_parasol's 18-degree panels reached -16.33). Bounds only size culling, so this costs nothing.
	 */
	public static final float OVERHANG_TOLERANCE = 0.5F;
	public static final String DEFAULT_SKIN_ID = "rig";

	public DynamicBlockRig {
		if (rig == null || skin == null) throw new IllegalArgumentException("A block rig needs a rig and its skin");
		if (rig.bones().size() > MAX_BONES) {
			throw new IllegalArgumentException("A block rig may have at most " + MAX_BONES + " bones, not "
					+ rig.bones().size());
		}
		if (rig.cubeCount() > MAX_CUBES) {
			throw new IllegalArgumentException("A block rig may have at most " + MAX_CUBES + " cubes, not "
					+ rig.cubeCount());
		}
		int width = skin.texture().width();
		int height = skin.texture().height();
		if (width > MAX_SKIN_SIZE || height > MAX_SKIN_SIZE) {
			throw new IllegalArgumentException("A block rig skin may be at most " + MAX_SKIN_SIZE + "x" + MAX_SKIN_SIZE
					+ ", not " + width + "x" + height);
		}
		rig.validateForBlock(width, height);
		Map<String, Float> copied = new LinkedHashMap<>();
		if (ease != null) {
			for (var entry : ease.entrySet()) {
				String state = entry.getKey();
				Float seconds = entry.getValue();
				if (state == null || !rig.states().contains(state)) {
					throw new IllegalArgumentException("Eased state '" + state + "' is not a declared rig state "
							+ rig.states());
				}
				if (seconds == null || !Float.isFinite(seconds) || seconds < 0 || seconds > MAX_EASE_SECONDS) {
					throw new IllegalArgumentException("State '" + state + "' ease must be 0.." + (int) MAX_EASE_SECONDS
							+ " seconds");
				}
				if (seconds > 0) copied.put(state, seconds);
			}
		}
		ease = Collections.unmodifiableMap(copied);
		List<String> glowing = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (String bone : glowingBones == null ? List.<String>of() : glowingBones) {
			if (bone == null || rig.bone(bone) == null) {
				throw new IllegalArgumentException("Glowing bone '" + bone + "' is not a bone of the block rig");
			}
			if (seen.add(bone)) glowing.add(bone);
		}
		glowingBones = List.copyOf(glowing);
	}

	public DynamicBlockRig(DynamicRig rig, DynamicBlockTexture skin) {
		this(rig, skin, Map.of(), List.of());
	}

	/** Same rig; changes of {@code state.<state>} take {@code seconds} to play out on every client (0 snaps). */
	public DynamicBlockRig withEase(String state, float seconds) {
		Map<String, Float> next = new LinkedHashMap<>(ease);
		next.put(state, seconds);
		return new DynamicBlockRig(rig, skin, next, glowingBones);
	}

	/** Same rig with these bones' own cubes drawn full-bright (cores, flames, lenses). */
	public DynamicBlockRig withGlowingBones(String... bones) {
		return new DynamicBlockRig(rig, skin, ease, List.of(bones));
	}

	/** Same rig on a renamed skin texture (default {@value #DEFAULT_SKIN_ID}). */
	public DynamicBlockRig withSkinId(String id) {
		return new DynamicBlockRig(rig, new DynamicBlockTexture(id, skin.hash(), skin.texture()), ease, glowingBones);
	}

	public boolean glows() {
		return !glowingBones.isEmpty();
	}

	public float ease(String state) {
		Float seconds = ease.get(state);
		return seconds == null ? 0 : seconds;
	}

	/** Rest-pose bounds in rig pixels: min x, y, z then max x, y, z. */
	public float[] restBounds() {
		return DynamicRigMesh.bounds(DynamicRigMesh.bake(DynamicRigPose.compile(rig, DynamicRigSource.BLOCK),
				skin.texture().width(), skin.texture().height()));
	}

	/** Rest-pose bounds in north-authored block-element pixels (0..16 is the root cell): min x, y, z then max x, y, z. */
	public float[] restElementBounds() {
		float[] rig = restBounds();
		return new float[] {8 - rig[3], 16 - rig[4], 8 + rig[2], 8 - rig[0], 16 - rig[1], 8 + rig[5]};
	}

	/** Checks the rest pose stays over the block's reserved cells (one block of overhang allowed). */
	public void validateFor(DynamicBlockProperties block) {
		int minX = 0, minY = 0, minZ = 0, maxX = 0, maxY = 0, maxZ = 0;
		if (block != null && block.assembly() != null) {
			for (BlockPos cell : block.assembly().initialVariant().footprint()) {
				minX = Math.min(minX, cell.getX());
				minY = Math.min(minY, cell.getY());
				minZ = Math.min(minZ, cell.getZ());
				maxX = Math.max(maxX, cell.getX());
				maxY = Math.max(maxY, cell.getY());
				maxZ = Math.max(maxZ, cell.getZ());
			}
		}
		float[] low = {minX * 16 - OVERHANG, minY * 16 - OVERHANG, minZ * 16 - OVERHANG};
		float[] high = {(maxX + 1) * 16 + OVERHANG, (maxY + 1) * 16 + OVERHANG, (maxZ + 1) * 16 + OVERHANG};
		float[] bounds = restElementBounds();
		for (int axis = 0; axis < 3; axis++) {
			if (bounds[axis] < low[axis] - OVERHANG_TOLERANCE || bounds[axis + 3] > high[axis] + OVERHANG_TOLERANCE) {
				throw new IllegalArgumentException("Block rig rest pose covers element x " + fmt(bounds[0]) + ".."
						+ fmt(bounds[3]) + ", y " + fmt(bounds[1]) + ".." + fmt(bounds[4]) + ", z " + fmt(bounds[2])
						+ ".." + fmt(bounds[5]) + " pixels; keep it within x " + fmt(low[0]) + ".." + fmt(high[0])
						+ ", y " + fmt(low[1]) + ".." + fmt(high[1]) + ", z " + fmt(low[2]) + ".." + fmt(high[2])
						+ " (the reserved cells plus one block; rig (x, y, z) is element (8 - x, 16 - y, 8 + z))");
			}
		}
	}

	private static String fmt(float value) {
		return value == (int) value ? Integer.toString((int) value) : String.format(java.util.Locale.ROOT, "%.2f", value);
	}
}
