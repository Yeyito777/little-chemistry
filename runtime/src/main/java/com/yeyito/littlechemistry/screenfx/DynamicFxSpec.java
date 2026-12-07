package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.content.DynamicContentType;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A definition's camera/screen effects and the light it casts. Attach with {@code GeneratedContentBuilder.fx(...)};
 * see {@code reference/contracts/screen-fx.md}.
 *
 * @param light    real-time light while carried (or null)
 * @param effects  named screen effect presets, played by behavior or tied to a state (at most {@link #MAX_EFFECTS})
 * @param overlays full-screen pictures the effects may draw (at most {@link #MAX_OVERLAYS})
 */
public record DynamicFxSpec(DynamicLightSpec light, List<DynamicScreenEffect> effects, List<DynamicFxOverlay> overlays) {
	public static final DynamicFxSpec NONE = new DynamicFxSpec(null, List.of(), List.of());
	public static final int MAX_EFFECTS = 8;
	public static final int MAX_OVERLAYS = 4;

	public DynamicFxSpec {
		effects = effects == null ? List.of() : List.copyOf(effects);
		overlays = overlays == null ? List.of() : List.copyOf(overlays);
		if (effects.size() > MAX_EFFECTS) {
			throw new IllegalArgumentException("At most " + MAX_EFFECTS + " screen effects per content");
		}
		if (overlays.size() > MAX_OVERLAYS) {
			throw new IllegalArgumentException("At most " + MAX_OVERLAYS + " screen overlays per content");
		}
		Set<String> overlayIds = new HashSet<>();
		for (DynamicFxOverlay overlay : overlays) {
			if (!overlayIds.add(overlay.id())) {
				throw new IllegalArgumentException("Duplicate screen overlay id '" + overlay.id() + "'");
			}
		}
		Set<String> effectIds = new HashSet<>();
		for (DynamicScreenEffect effect : effects) {
			if (!effectIds.add(effect.id())) {
				throw new IllegalArgumentException("Duplicate screen effect id '" + effect.id() + "'");
			}
			if (!effect.hasVisibleLayer()) {
				throw new IllegalArgumentException("Screen effect '" + effect.id() + "' has no layer: add shake, fov, "
						+ "roll, tint/flash, vignette, overlay, blur, distortion, grade, aberration, or fog");
			}
			if (effect.overlay() != null && !overlayIds.contains(effect.overlay())) {
				throw new IllegalArgumentException("Screen effect '" + effect.id() + "' draws undefined overlay '"
						+ effect.overlay() + "'; add it with DynamicFxSpec.withOverlay");
			}
		}
	}

	/** Only light. */
	public static DynamicFxSpec light(DynamicLightSpec light) {
		return new DynamicFxSpec(light, List.of(), List.of());
	}

	/** Only screen effects. */
	public static DynamicFxSpec effects(DynamicScreenEffect... effects) {
		return new DynamicFxSpec(null, List.of(effects), List.of());
	}

	public DynamicFxSpec withLight(DynamicLightSpec value) {
		return new DynamicFxSpec(value, effects, overlays);
	}

	public DynamicFxSpec withEffect(DynamicScreenEffect effect) {
		List<DynamicScreenEffect> next = new java.util.ArrayList<>(effects);
		next.add(effect);
		return new DynamicFxSpec(light, next, overlays);
	}

	/** Adds an overlay picture before the effects that draw it are added (or in any order through the constructor). */
	public DynamicFxSpec withOverlay(DynamicFxOverlay overlay) {
		List<DynamicFxOverlay> next = new java.util.ArrayList<>(overlays);
		next.add(overlay);
		return new DynamicFxSpec(light, effects, next);
	}

	public boolean isEmpty() {
		return light == null && effects.isEmpty() && overlays.isEmpty();
	}

	public DynamicScreenEffect effect(String id) {
		for (DynamicScreenEffect effect : effects) if (effect.id().equals(id)) return effect;
		return null;
	}

	public DynamicFxOverlay overlay(String id) {
		for (DynamicFxOverlay overlay : overlays) if (overlay.id().equals(id)) return overlay;
		return null;
	}

	/** Checks what only the owning definition knows: its kind and whether it is a fluid bucket. */
	public void validateFor(DynamicContentType type, boolean fluid) {
		if (light != null) light.validateFor(type);
		for (DynamicScreenEffect effect : effects) {
			DynamicFxTrigger.Kind kind = effect.trigger().kind();
			if (kind == DynamicFxTrigger.Kind.IN_FLUID && !fluid) {
				throw new IllegalArgumentException("Screen effect '" + effect.id() + "' triggers in_fluid, but this "
						+ "content places no fluid");
			}
			if (kind == DynamicFxTrigger.Kind.WORN && type != DynamicContentType.ARMOR) {
				throw new IllegalArgumentException("Screen effect '" + effect.id() + "' triggers while worn, but only "
						+ "armor is worn");
			}
			if ((kind == DynamicFxTrigger.Kind.HELD || kind == DynamicFxTrigger.Kind.MAIN_HAND
					|| kind == DynamicFxTrigger.Kind.USING) && type == DynamicContentType.ENTITY) {
				throw new IllegalArgumentException("Screen effect '" + effect.id() + "' triggers from a hand, but "
						+ "entities are not held; play it from behavior instead");
			}
		}
	}
}
