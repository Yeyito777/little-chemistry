package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockModelElement;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Makes a generated block join its neighbours like a fence, wall, pane, rail, hedge, cable, or pipe. The block's
 * custom model elements are its core (post); for each connected face the engine adds {@code arm} (authored on the
 * north face, turned to the others), and optional parts swap or cap it. Connections are recomputed when a neighbour
 * changes and synchronized, so collision follows the same parts (element {@code collision} flags).
 *
 * <p>Rules ({@code connectTo}, any match connects): {@code same} (this block), {@code trait:<id>} (any block with that
 * shared trait, {@code DynamicTraits.has(level, pos, id)}), {@code solid} (a sturdy neighbour face), {@code tag:<namespace:path>} (a vanilla block tag
 * such as {@code minecraft:fences} or {@code minecraft:walls}), {@code block:<namespace:path>}, {@code energy},
 * {@code fluid}, {@code item} (a conduit or port of that medium facing this block; for fluid/item also any vanilla
 * tank or inventory), and {@code port} (any of the three). A conduit always connects to its own medium.</p>
 *
 * @param armUp    optional part for an upward connection; null turns {@code arm} upward
 * @param armDown  optional part for a downward connection; null turns {@code arm} downward
 * @param straight optional replacement for the core when exactly two opposite faces connect (authored north-south;
 *                 a wall without its post, a pipe without its joint); null keeps the core
 * @param cap      optional part on each allowed face that is NOT connected (authored north: pipe end flanges)
 * @param mergeFaces hide model faces lying on a connected side of the block (seamless glass, hedges, pipes)
 */
public record DynamicBlockConnections(
		List<String> connectTo,
		List<String> traits,
		DynamicConnectionSides sides,
		List<DynamicBlockModelElement> arm,
		List<DynamicBlockModelElement> armUp,
		List<DynamicBlockModelElement> armDown,
		List<DynamicBlockModelElement> straight,
		List<DynamicBlockModelElement> cap,
		boolean mergeFaces
) {
	public static final int MAX_RULES = 8;
	public static final int MAX_TRAITS = 8;
	public static final int MAX_PART_ELEMENTS = 16;
	public static final int MAX_STRAIGHT_ELEMENTS = 32;
	private static final Pattern TRAIT = Pattern.compile("[a-z][a-z0-9_]{0,31}");
	private static final Pattern RESOURCE = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

	public DynamicBlockConnections {
		connectTo = connectTo == null ? List.of() : List.copyOf(connectTo);
		traits = traits == null ? List.of() : List.copyOf(traits);
		if (sides == null) sides = DynamicConnectionSides.HORIZONTAL;
		arm = arm == null ? List.of() : List.copyOf(arm);
		armUp = armUp == null ? null : List.copyOf(armUp);
		armDown = armDown == null ? null : List.copyOf(armDown);
		straight = straight == null ? null : List.copyOf(straight);
		cap = cap == null ? List.of() : List.copyOf(cap);
		if (connectTo.size() > MAX_RULES) throw new IllegalArgumentException("At most " + MAX_RULES + " connectTo rules");
		for (String rule : connectTo) validateRule(rule);
		if (traits.size() > MAX_TRAITS) throw new IllegalArgumentException("At most " + MAX_TRAITS + " traits");
		for (String trait : traits) {
			if (trait == null || !TRAIT.matcher(trait).matches()) {
				throw new IllegalArgumentException("Connection trait must match [a-z][a-z0-9_]{0,31}: " + trait);
			}
		}
		requirePart("arm", arm, MAX_PART_ELEMENTS);
		requirePart("armUp", armUp, MAX_PART_ELEMENTS);
		requirePart("armDown", armDown, MAX_PART_ELEMENTS);
		requirePart("straight", straight, MAX_STRAIGHT_ELEMENTS);
		requirePart("cap", cap, MAX_PART_ELEMENTS);
	}

	/** Connects on the four horizontal faces by the given rules, with no parts yet. */
	public static DynamicBlockConnections to(String... rules) {
		return new DynamicBlockConnections(List.of(rules), List.of(), DynamicConnectionSides.HORIZONTAL,
				List.of(), null, null, null, List.of(), false);
	}

	public DynamicBlockConnections sides(DynamicConnectionSides value) {
		return new DynamicBlockConnections(connectTo, traits, value, arm, armUp, armDown, straight, cap, mergeFaces);
	}

	/**
	 * Older join traits, kept so saved blocks keep joining; they read as flags of the shared trait vocabulary. New
	 * blocks declare traits with the {@code little_chemistry:traits} component instead.
	 */
	public DynamicBlockConnections traits(String... value) {
		return new DynamicBlockConnections(connectTo, List.of(value), sides, arm, armUp, armDown, straight, cap, mergeFaces);
	}

	public DynamicBlockConnections arm(DynamicBlockModelElement... value) {
		return new DynamicBlockConnections(connectTo, traits, sides, List.of(value), armUp, armDown, straight, cap, mergeFaces);
	}

	public DynamicBlockConnections armUp(DynamicBlockModelElement... value) {
		return new DynamicBlockConnections(connectTo, traits, sides, arm, List.of(value), armDown, straight, cap, mergeFaces);
	}

	public DynamicBlockConnections armDown(DynamicBlockModelElement... value) {
		return new DynamicBlockConnections(connectTo, traits, sides, arm, armUp, List.of(value), straight, cap, mergeFaces);
	}

	public DynamicBlockConnections straight(DynamicBlockModelElement... value) {
		return new DynamicBlockConnections(connectTo, traits, sides, arm, armUp, armDown, List.of(value), cap, mergeFaces);
	}

	public DynamicBlockConnections cap(DynamicBlockModelElement... value) {
		return new DynamicBlockConnections(connectTo, traits, sides, arm, armUp, armDown, straight, List.of(value), mergeFaces);
	}

	public DynamicBlockConnections mergeFaces(boolean value) {
		return new DynamicBlockConnections(connectTo, traits, sides, arm, armUp, armDown, straight, cap, value);
	}

	public java.util.stream.Stream<DynamicBlockModelElement> partElements() {
		java.util.stream.Stream.Builder<DynamicBlockModelElement> all = java.util.stream.Stream.builder();
		arm.forEach(all);
		cap.forEach(all);
		if (armUp != null) armUp.forEach(all);
		if (armDown != null) armDown.forEach(all);
		if (straight != null) straight.forEach(all);
		return all.build();
	}

	static void validateRule(String rule) {
		if (rule == null) throw new IllegalArgumentException("Connection rule is null");
		switch (rule) {
			case "same", "solid", "port", "energy", "fluid", "item" -> {
				return;
			}
			default -> { }
		}
		if (rule.startsWith("trait:") && TRAIT.matcher(rule.substring(6)).matches()) return;
		if ((rule.startsWith("tag:") && RESOURCE.matcher(rule.substring(4)).matches())
				|| (rule.startsWith("block:") && RESOURCE.matcher(rule.substring(6)).matches())) return;
		throw new IllegalArgumentException("Unknown connection rule '" + rule + "'; use same, solid, port, energy, fluid, "
				+ "item, trait:<id>, tag:<namespace:path>, or block:<namespace:path>");
	}

	private static void requirePart(String name, List<DynamicBlockModelElement> part, int max) {
		if (part == null) return;
		if (part.size() > max) {
			throw new IllegalArgumentException("Connection part '" + name + "' may have at most " + max + " elements");
		}
		for (DynamicBlockModelElement element : part) {
			if (element == null) throw new IllegalArgumentException("Connection part '" + name + "' has a null element");
			if (element.rotation() != null) {
				throw new IllegalArgumentException("Connection part '" + name + "' elements must be unrotated cuboids "
						+ "(the engine turns them to each face)");
			}
		}
	}
}
