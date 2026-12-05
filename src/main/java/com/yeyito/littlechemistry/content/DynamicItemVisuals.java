package com.yeyito.littlechemistry.content;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How an item looks beyond its icon: textures selected by native bow/crossbow use and charged-state model properties,
 * and an optional 3D {@link DynamicHeldModel} shown in hands, on the ground, in frames and on heads.
 */
public record DynamicItemVisuals(List<DynamicItemTexture> states, DynamicHeldModel heldModel) {
	public static final String PULLING_0 = "pulling_0";
	public static final String PULLING_1 = "pulling_1";
	public static final String PULLING_2 = "pulling_2";
	public static final String CHARGED = "charged";
	public static final String CHARGED_FIREWORK = "charged_firework";
	private static final Set<String> BOW_STATES = Set.of(PULLING_0, PULLING_1, PULLING_2);
	private static final Set<String> CROSSBOW_STATES = Set.of(
			PULLING_0, PULLING_1, PULLING_2, CHARGED, CHARGED_FIREWORK);
	public static final DynamicItemVisuals NONE = new DynamicItemVisuals(List.of());
	/** Other items may name icon states after held states: the icon shows the first whose state is non-zero. */
	public static final int MAX_STATES = DynamicHeldState.MAX_VALUES;

	/** State textures only, as before held models. */
	public DynamicItemVisuals(List<DynamicItemTexture> states) {
		this(states, null);
	}

	/** Only a held model; the flat icon stays the definition's texture. */
	public static DynamicItemVisuals held(DynamicHeldModel heldModel) {
		return new DynamicItemVisuals(List.of(), heldModel);
	}

	public DynamicItemVisuals withHeldModel(DynamicHeldModel value) {
		return new DynamicItemVisuals(states, value);
	}

	public DynamicItemVisuals {
		if (states == null) throw new IllegalArgumentException("Item visual states are required");
		if (states.size() > MAX_STATES) {
			throw new IllegalArgumentException("Items may define at most " + MAX_STATES + " visual states");
		}
		Map<String, DynamicItemTexture> unique = new LinkedHashMap<>();
		for (DynamicItemTexture state : states) {
			if (state == null || unique.putIfAbsent(state.id(), state) != null) {
				throw new IllegalArgumentException("Item visual state IDs must be unique");
			}
		}
		states = List.copyOf(unique.values());
	}

	public boolean isEmpty() {
		return states.isEmpty() && heldModel == null;
	}

	public DynamicItemTexture state(String id) {
		for (DynamicItemTexture state : states) if (state.id().equals(id)) return state;
		return null;
	}

	public String textureHash(String id, String fallback) {
		DynamicItemTexture state = state(id);
		return state == null ? fallback : state.hash();
	}

	/**
	 * For items other than bows and crossbows: the texture of the first icon state whose {@code state.<id>} is non-zero
	 * on this stack, or null for the base icon.
	 */
	public String heldStateTextureHash(DynamicHeldState heldState) {
		if (heldState == null || states.isEmpty()) return null;
		for (DynamicItemTexture state : states) {
			Float value = heldState.values().get(state.id());
			if (value != null && value != 0F) return state.hash();
		}
		return null;
	}

	/** The held model's skin hash, or null. */
	public String heldSkinHash() {
		return heldModel == null ? null : heldModel.skin().hash();
	}

	/** Icon-sized state textures (extruded like the icon); the held skin is separate. */
	public Set<String> textureHashes() {
		return states.stream().map(DynamicItemTexture::hash)
				.collect(java.util.stream.Collectors.toUnmodifiableSet());
	}

	/** Allows empty state sets for definitions created before stateful projectile artwork. */
	public void validateFor(DynamicHeldType heldType) {
		Set<String> allowed = switch (heldType) {
			case BOW -> BOW_STATES;
			case CROSSBOW -> CROSSBOW_STATES;
			default -> null;
		};
		if (allowed == null) {
			for (DynamicItemTexture state : states) {
				if (CROSSBOW_STATES.contains(state.id())) {
					throw new IllegalArgumentException("Item visual state " + state.id()
							+ " belongs to bows and crossbows; name icon states after held states");
				}
			}
			return;
		}
		if (states.size() > CROSSBOW_STATES.size()) {
			throw new IllegalArgumentException("Bows and crossbows define at most five visual states");
		}
		for (DynamicItemTexture state : states) {
			if (!allowed.contains(state.id())) {
				throw new IllegalArgumentException("Held type " + heldType.serializedName()
						+ " does not support item visual state " + state.id());
			}
		}
	}

	/** Requires complete native animation frames for newly generated bows and crossbows. */
	public void requireCompleteFor(DynamicHeldType heldType) {
		validateFor(heldType);
		Set<String> required = switch (heldType) {
			case BOW -> BOW_STATES;
			case CROSSBOW -> CROSSBOW_STATES;
			default -> Set.of();
		};
		Set<String> actual = states.stream().map(DynamicItemTexture::id)
				.collect(java.util.stream.Collectors.toUnmodifiableSet());
		if (!actual.containsAll(required)) {
			Set<String> missing = new java.util.TreeSet<>(required);
			missing.removeAll(actual);
			throw new IllegalArgumentException("Held type " + heldType.serializedName()
					+ " requires item visual states " + missing);
		}
	}
}
