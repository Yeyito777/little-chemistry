package com.yeyito.littlechemistry.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A rig compiled for repeated posing: bones in parent-first order and parsed channel expressions. Shared by the client
 * model (which copies poses into vanilla ModelParts) and {@link DynamicRigMesh} (which bakes quads for previews/tests).
 */
public final class DynamicRigPose {
	/** Floats per bone in a pose buffer: pivot xyz (pixels), rotation xyz (radians), scale xyz. */
	public static final int STRIDE = 9;

	private final DynamicRig rig;
	private final List<DynamicRigBone> bones;
	private final int[] parents;
	private final String[] anchors;
	private final int[] channelBone;
	private final DynamicRigAnimation.Target[] channelTarget;
	private final DynamicRigExpression[][] channelAxes;
	private final int sourceCount;

	private DynamicRigPose(DynamicRig rig, Set<DynamicRigSource> allowed) {
		this.rig = rig;
		this.bones = rig.topologicalBones();
		Map<String, Integer> indices = new HashMap<>();
		for (int index = 0; index < bones.size(); index++) indices.put(bones.get(index).id(), index);
		parents = new int[bones.size()];
		anchors = new String[bones.size()];
		for (int index = 0; index < bones.size(); index++) {
			String parent = bones.get(index).parent();
			Integer parentIndex = parent == null ? null : indices.get(parent);
			parents[index] = parentIndex == null ? -1 : parentIndex;
			anchors[index] = parentIndex == null ? parent : null;
		}
		DynamicRig.SourceTable table = new DynamicRig.SourceTable(allowed, rig.states());
		int count = rig.animations().size();
		channelBone = new int[count];
		channelTarget = new DynamicRigAnimation.Target[count];
		channelAxes = new DynamicRigExpression[count][3];
		for (int index = 0; index < count; index++) {
			DynamicRigAnimation animation = rig.animations().get(index);
			channelBone[index] = indices.get(animation.bone());
			channelTarget[index] = animation.target();
			for (int axis = 0; axis < 3; axis++) {
				String expression = animation.axis(axis);
				channelAxes[index][axis] = expression == null ? null : table.parse(expression);
			}
		}
		sourceCount = DynamicRigSource.COUNT + rig.states().size() * (DynamicRigSource.integrates(allowed) ? 2 : 1);
	}

	public static DynamicRigPose compile(DynamicRig rig, Set<DynamicRigSource> allowed) {
		return new DynamicRigPose(rig, allowed);
	}

	public DynamicRig rig() {
		return rig;
	}

	/** Bones in evaluation order; pose buffers and {@link #parent(int)} use these indices. */
	public List<DynamicRigBone> bones() {
		return bones;
	}

	/** Index of the parent bone, or -1 for the model root or an external anchor. */
	public int parent(int bone) {
		return parents[bone];
	}

	/** Anchor name a top-level armor bone hangs from, or null. */
	public String anchor(int bone) {
		return anchors[bone];
	}

	public int sourceCount() {
		return sourceCount;
	}

	public double[] newSources() {
		return new double[sourceCount];
	}

	public float[] newPose() {
		return new float[bones.size() * STRIDE];
	}

	public boolean animated() {
		return channelBone.length > 0;
	}

	/** Rest pose followed by every channel evaluated against {@code sources}. */
	public void evaluate(double[] sources, float[] pose) {
		for (int index = 0; index < bones.size(); index++) {
			DynamicRigBone bone = bones.get(index);
			int base = index * STRIDE;
			pose[base] = bone.pivotX();
			pose[base + 1] = bone.pivotY();
			pose[base + 2] = bone.pivotZ();
			pose[base + 3] = (float) Math.toRadians(bone.rotationX());
			pose[base + 4] = (float) Math.toRadians(bone.rotationY());
			pose[base + 5] = (float) Math.toRadians(bone.rotationZ());
			pose[base + 6] = 1;
			pose[base + 7] = 1;
			pose[base + 8] = 1;
		}
		if (sources == null) return;
		for (int channel = 0; channel < channelBone.length; channel++) {
			int base = channelBone[channel] * STRIDE;
			for (int axis = 0; axis < 3; axis++) {
				DynamicRigExpression expression = channelAxes[channel][axis];
				if (expression == null) continue;
				double value = expression.evaluate(sources);
				switch (channelTarget[channel]) {
					// Reduced in double first: time*360 after hours of world time would otherwise step by whole degrees.
					case ROTATION -> pose[base + 3 + axis] += (float) Math.toRadians(value % 360.0);
					case POSITION -> pose[base + axis] += (float) value;
					case SCALE -> pose[base + 6 + axis] = (float) value;
				}
			}
		}
	}
}
