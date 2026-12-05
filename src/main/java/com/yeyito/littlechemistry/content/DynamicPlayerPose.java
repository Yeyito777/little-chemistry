package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A pose for the player's own body, layered on Minecraft's animation. Channels are {@link DynamicRigAnimation}s on the
 * six vanilla player parts ({@code head}, {@code body}, {@code right_arm}, {@code left_arm}, {@code right_leg},
 * {@code left_leg}) and on the two first-person hands ({@code right_hand}, {@code left_hand}): rotation adds degrees,
 * position adds pixels, scale multiplies, exactly as on a rig. {@code blend} (an expression, clamped 0..1, default 1)
 * fades the whole pose in and out. Parts listed in {@code overrides} replace vanilla's rotation instead of adding to it
 * (weighted by blend), so a two-handed carry holds still while walking; other parts keep vanilla's swing plus the channel.
 *
 * <p>First-person hand channels move the whole arm-and-item for that hand in screen space through the hand: position in
 * pixels (x right, y up, z toward the viewer), rotation in degrees about those axes. {@code firstPersonArms} chooses
 * whether bare arms draw as vanilla, always both, or never.</p>
 */
public record DynamicPlayerPose(List<DynamicRigAnimation> channels, List<String> overrides, String blend,
		List<String> states, FirstPersonArms firstPersonArms) {
	public static final int MAX_CHANNELS = 32;

	/** The posable parts; the last two exist only in first person. */
	public enum Part {
		HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG, RIGHT_HAND, LEFT_HAND;

		public static final int COUNT = values().length;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public boolean firstPerson() {
			return this == RIGHT_HAND || this == LEFT_HAND;
		}

		public static Part find(String name) {
			for (Part part : values()) if (part.serializedName().equals(name)) return part;
			return null;
		}
	}

	/** First-person bare arms: vanilla (main hand only when empty), both always, or none (items still draw). */
	public enum FirstPersonArms {
		VANILLA, BOTH, HIDDEN;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static FirstPersonArms parse(String value) {
			for (FirstPersonArms arms : values()) if (arms.serializedName().equals(value)) return arms;
			throw new IllegalArgumentException("firstPersonArms must be vanilla, both or hidden, not: " + value);
		}
	}

	public DynamicPlayerPose {
		channels = List.copyOf(channels == null ? List.of() : channels);
		overrides = List.copyOf(overrides == null ? List.of() : overrides);
		states = List.copyOf(states == null ? List.of() : states);
		blend = blend == null || blend.isBlank() ? null : blend.strip();
		firstPersonArms = firstPersonArms == null ? FirstPersonArms.VANILLA : firstPersonArms;
		if (channels.size() > MAX_CHANNELS) {
			throw new IllegalArgumentException("A player pose may have at most " + MAX_CHANNELS + " channels, not " + channels.size());
		}
		if (states.size() > DynamicRig.MAX_STATES) {
			throw new IllegalArgumentException("A player pose may declare at most " + DynamicRig.MAX_STATES + " states");
		}
		Set<String> stateNames = new HashSet<>();
		for (String state : states) {
			if (state == null || !state.matches("[a-z][a-z0-9_]{0,31}") || !stateNames.add(state)) {
				throw new IllegalArgumentException("Pose state '" + state + "' must be a unique lowercase identifier");
			}
		}
		Set<String> seen = new HashSet<>();
		DynamicRig.SourceTable table = new DynamicRig.SourceTable(DynamicRigSource.PLAYER, states);
		for (DynamicRigAnimation channel : channels) {
			if (Part.find(channel.bone()) == null) {
				throw new IllegalArgumentException("Pose channel on '" + channel.bone() + "': pose parts are head, body, "
						+ "right_arm, left_arm, right_leg, left_leg (third person) and right_hand, left_hand (first person)");
			}
			if (!seen.add(channel.bone() + "." + channel.target())) {
				throw new IllegalArgumentException("Pose part '" + channel.bone() + "' has more than one "
						+ channel.target().serializedName() + " channel; combine them in one expression");
			}
			for (int axis = 0; axis < 3; axis++) if (channel.axis(axis) != null) table.parse(channel.axis(axis));
		}
		Set<String> overridden = new HashSet<>();
		for (String part : overrides) {
			Part found = Part.find(part);
			if (found == null || found.firstPerson()) {
				throw new IllegalArgumentException("Override '" + part + "' must be one of head, body, right_arm, left_arm, "
						+ "right_leg, left_leg");
			}
			if (!overridden.add(part)) throw new IllegalArgumentException("Override '" + part + "' is listed twice");
		}
		if (blend != null) table.parse(blend);
		if (channels.isEmpty() && firstPersonArms == FirstPersonArms.VANILLA) {
			throw new IllegalArgumentException("A player pose needs at least one channel (or a firstPersonArms choice)");
		}
	}

	public static Builder builder() {
		return new Builder();
	}

	public boolean hasFirstPerson() {
		for (DynamicRigAnimation channel : channels) if (Part.find(channel.bone()).firstPerson()) return true;
		return false;
	}

	public boolean hasThirdPerson() {
		for (DynamicRigAnimation channel : channels) if (!Part.find(channel.bone()).firstPerson()) return true;
		return false;
	}

	public Compiled compile() {
		return new Compiled(this);
	}

	/** Fluent authoring, shaped like {@link DynamicRigBuilder}'s animation calls. */
	public static final class Builder {
		private final List<DynamicRigAnimation> channels = new ArrayList<>();
		private final List<String> overrides = new ArrayList<>();
		private final List<String> states = new ArrayList<>();
		private String blend;
		private FirstPersonArms arms = FirstPersonArms.VANILLA;

		private Builder() {
		}

		/** Degrees added to the part's rotation (or replacing vanilla's, for overridden parts); null axes are untouched. */
		public Builder rotate(String part, String x, String y, String z) {
			channels.add(new DynamicRigAnimation(part, DynamicRigAnimation.Target.ROTATION, x, y, z));
			return this;
		}

		/** Pixels added to the part's pivot (first-person hands: screen pixels, x right, y up, z toward you). */
		public Builder move(String part, String x, String y, String z) {
			channels.add(new DynamicRigAnimation(part, DynamicRigAnimation.Target.POSITION, x, y, z));
			return this;
		}

		/** Multiplies the part (and what hangs from it); 0 hides it. */
		public Builder scale(String part, String x, String y, String z) {
			channels.add(new DynamicRigAnimation(part, DynamicRigAnimation.Target.SCALE, x, y, z));
			return this;
		}

		/** These parts take the pose's rotation instead of vanilla's (walk swing, item arm poses), weighted by blend. */
		public Builder override(String... parts) {
			overrides.addAll(List.of(parts));
			return this;
		}

		/** 0..1 weight of the whole pose, e.g. {@code "smoothstep(0, 0.25, form_time)"} or {@code "using"}. */
		public Builder blend(String expression) {
			blend = expression;
			return this;
		}

		/** Declares {@code state.<name>}, set by behavior with {@code DynamicPlayerForms.setState}. */
		public Builder state(String name) {
			states.add(name);
			return this;
		}

		public Builder firstPersonArms(FirstPersonArms value) {
			arms = value;
			return this;
		}

		public DynamicPlayerPose build() {
			return new DynamicPlayerPose(channels, overrides, blend, states, arms);
		}
	}

	/**
	 * A pose ready to evaluate every frame. {@link #evaluate} writes, per {@link Part}, {@link #STRIDE} floats: rotation
	 * xyz (radians), position xyz (pixels), scale xyz, then the clamped blend weight once at {@link #weightIndex()}.
	 */
	public static final class Compiled {
		public static final int STRIDE = 9;
		private final DynamicPlayerPose pose;
		private final int[] channelPart;
		private final DynamicRigAnimation.Target[] channelTarget;
		private final DynamicRigExpression[][] channelAxes;
		private final DynamicRigExpression blend;
		private final boolean[] overridden = new boolean[Part.COUNT];
		private final boolean[] touched = new boolean[Part.COUNT];
		private final int sourceCount;

		private Compiled(DynamicPlayerPose pose) {
			this.pose = pose;
			DynamicRig.SourceTable table = new DynamicRig.SourceTable(DynamicRigSource.PLAYER, pose.states());
			int count = pose.channels().size();
			channelPart = new int[count];
			channelTarget = new DynamicRigAnimation.Target[count];
			channelAxes = new DynamicRigExpression[count][3];
			for (int index = 0; index < count; index++) {
				DynamicRigAnimation channel = pose.channels().get(index);
				channelPart[index] = Part.find(channel.bone()).ordinal();
				touched[channelPart[index]] = true;
				channelTarget[index] = channel.target();
				for (int axis = 0; axis < 3; axis++) {
					channelAxes[index][axis] = channel.axis(axis) == null ? null : table.parse(channel.axis(axis));
				}
			}
			blend = pose.blend() == null ? null : table.parse(pose.blend());
			for (String part : pose.overrides()) {
				overridden[Part.find(part).ordinal()] = true;
				touched[Part.find(part).ordinal()] = true;
			}
			sourceCount = DynamicRigSource.COUNT + pose.states().size();
		}

		public DynamicPlayerPose pose() {
			return pose;
		}

		public int sourceCount() {
			return sourceCount;
		}

		public double[] newSources() {
			return new double[sourceCount];
		}

		public float[] newOutput() {
			return new float[Part.COUNT * STRIDE + 1];
		}

		public int weightIndex() {
			return Part.COUNT * STRIDE;
		}

		public boolean overrides(Part part) {
			return overridden[part.ordinal()];
		}

		/** Whether any channel or override touches the part. */
		public boolean touches(Part part) {
			return touched[part.ordinal()];
		}

		public void evaluate(double[] sources, float[] out) {
			for (int part = 0; part < Part.COUNT; part++) {
				int base = part * STRIDE;
				for (int index = 0; index < 6; index++) out[base + index] = 0;
				out[base + 6] = 1;
				out[base + 7] = 1;
				out[base + 8] = 1;
			}
			for (int channel = 0; channel < channelPart.length; channel++) {
				int base = channelPart[channel] * STRIDE;
				for (int axis = 0; axis < 3; axis++) {
					DynamicRigExpression expression = channelAxes[channel][axis];
					if (expression == null) continue;
					float value = (float) expression.evaluate(sources);
					switch (channelTarget[channel]) {
						case ROTATION -> out[base + axis] = (float) Math.toRadians(value);
						case POSITION -> out[base + 3 + axis] = value;
						case SCALE -> out[base + 6 + axis] = value;
					}
				}
			}
			double weight = blend == null ? 1 : blend.evaluate(sources);
			out[weightIndex()] = (float) Math.max(0, Math.min(1, weight));
		}

		/**
		 * Layers part {@code part} of an evaluated pose onto a vanilla part pose given as rotation xyz (radians),
		 * pivot xyz and scale xyz in {@code target}, in place.
		 */
		public void layer(Part part, float[] out, float[] target) {
			if (!touched[part.ordinal()]) return;
			float weight = out[weightIndex()];
			if (weight <= 0) return;
			int base = part.ordinal() * STRIDE;
			for (int axis = 0; axis < 3; axis++) {
				float rotation = out[base + axis];
				target[axis] = overridden[part.ordinal()]
						? target[axis] + (rotation - target[axis]) * weight
						: target[axis] + rotation * weight;
				target[3 + axis] += out[base + 3 + axis] * weight;
				target[6 + axis] *= 1 + (out[base + 6 + axis] - 1) * weight;
			}
		}
	}
}
