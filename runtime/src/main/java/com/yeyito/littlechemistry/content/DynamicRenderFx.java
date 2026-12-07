package com.yeyito.littlechemistry.content;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Optional render effects of one content: emissive glow layers over its textures, frame animations of its textures, and
 * a library of beam/arc/rope/trail styles that behavior triggers (and trails may trigger themselves). See
 * {@code reference/contracts/renderfx.md}.
 *
 * @param glows      up to 8 glow layers
 * @param animations up to 8 texture animations
 * @param beams      up to 8 beam styles with distinct ids
 */
public record DynamicRenderFx(List<DynamicGlowLayer> glows, List<DynamicTextureAnimation> animations,
		List<DynamicBeamStyle> beams) {
	public static final DynamicRenderFx NONE = new DynamicRenderFx(List.of(), List.of(), List.of());
	public static final int MAX_GLOWS = 8;
	public static final int MAX_ANIMATIONS = 8;
	public static final int MAX_BEAMS = 8;
	/** Pixels of glow layers, animation frames and beam textures together. */
	public static final int MAX_PIXELS = 262_144;

	public DynamicRenderFx {
		glows = glows == null ? List.of() : List.copyOf(glows);
		animations = animations == null ? List.of() : List.copyOf(animations);
		beams = beams == null ? List.of() : List.copyOf(beams);
		if (glows.size() > MAX_GLOWS) ValidationProblems.report("At most " + MAX_GLOWS + " glow layers");
		if (animations.size() > MAX_ANIMATIONS) ValidationProblems.report("At most " + MAX_ANIMATIONS + " texture animations");
		if (beams.size() > MAX_BEAMS) ValidationProblems.report("At most " + MAX_BEAMS + " beam styles");
		Set<String> ids = new HashSet<>();
		for (DynamicBeamStyle beam : beams) {
			if (!ids.add(beam.id())) ValidationProblems.report("Beam style id '" + beam.id() + "' is used twice");
		}
		Set<String> glowTargets = new HashSet<>();
		for (DynamicGlowLayer glow : glows) {
			if (!glowTargets.add(glow.target())) ValidationProblems.report("Two glow layers cover the same texture; merge them");
		}
		Set<String> animated = new HashSet<>();
		for (DynamicTextureAnimation animation : animations) {
			if (!animated.add(animation.target())) ValidationProblems.report("Two animations target the same texture");
		}
		long pixels = 0;
		for (DynamicGlowLayer glow : glows) pixels += (long) glow.texture().width() * glow.texture().height();
		for (DynamicTextureAnimation animation : animations) {
			pixels += (long) animation.width() * animation.height() * animation.frames().size();
		}
		for (DynamicBeamStyle beam : beams) {
			if (beam.texture() != null) pixels += (long) beam.texture().width() * beam.texture().height();
		}
		if (pixels > MAX_PIXELS) {
			ValidationProblems.report("Render effects use " + pixels + " pixels of glow, animation and beam textures; "
					+ "the limit is " + MAX_PIXELS);
		}
		Set<String> states = new LinkedHashSet<>();
		for (DynamicGlowLayer glow : glows) states.addAll(glow.stateNames());
		if (states.size() > DynamicGlowLayer.MAX_STATES) {
			ValidationProblems.report("Glow layers read at most " + DynamicGlowLayer.MAX_STATES + " distinct states");
		}
	}

	public static DynamicRenderFx of(List<DynamicGlowLayer> glows, List<DynamicTextureAnimation> animations,
			List<DynamicBeamStyle> beams) {
		return new DynamicRenderFx(glows, animations, beams);
	}

	public static DynamicRenderFx glows(DynamicGlowLayer... glows) {
		return new DynamicRenderFx(List.of(glows), List.of(), List.of());
	}

	public DynamicRenderFx withGlow(DynamicGlowLayer glow) {
		List<DynamicGlowLayer> next = new ArrayList<>(glows);
		next.add(glow);
		return new DynamicRenderFx(next, animations, beams);
	}

	public DynamicRenderFx withAnimation(DynamicTextureAnimation animation) {
		List<DynamicTextureAnimation> next = new ArrayList<>(animations);
		next.add(animation);
		return new DynamicRenderFx(glows, next, beams);
	}

	public DynamicRenderFx withBeam(DynamicBeamStyle beam) {
		List<DynamicBeamStyle> next = new ArrayList<>(beams);
		next.add(beam);
		return new DynamicRenderFx(glows, animations, next);
	}

	public boolean isEmpty() {
		return glows.isEmpty() && animations.isEmpty() && beams.isEmpty();
	}

	public DynamicBeamStyle beam(String id) {
		for (DynamicBeamStyle beam : beams) if (beam.id().equals(id)) return beam;
		return null;
	}

	public DynamicGlowLayer glow(String targetHash) {
		for (DynamicGlowLayer glow : glows) if (glow.target().equals(targetHash)) return glow;
		return null;
	}

	/** Every {@code state.<name>} the glow layers read, in a stable order. */
	public List<String> stateNames() {
		Set<String> states = new LinkedHashSet<>();
		for (DynamicGlowLayer glow : glows) states.addAll(glow.stateNames());
		return List.copyOf(states);
	}

	/** True when something on screen changes over time without a state change (pulses, animations). */
	public boolean animatesOverTime() {
		if (!animations.isEmpty()) return true;
		for (DynamicGlowLayer glow : glows) if (!glow.constant()) return true;
		return false;
	}

	/**
	 * Checks that every glow and animation targets one of {@code textures} (hash to width/height; animations may also
	 * target a glow layer's pixels) at the same size. Problems name the texture, so the AI can tell which one is wrong.
	 */
	public void validateTargets(Map<String, int[]> textures, String kind) {
		Map<String, int[]> targets = new HashMap<>(textures);
		for (DynamicGlowLayer glow : glows) {
			int[] size = textures.get(glow.target());
			if (size == null) {
				ValidationProblems.report("A glow layer targets a texture this " + kind + " does not draw; build it with "
						+ "DynamicGlowLayer.over(<the exact texture you pass to the builder or model>, glow)");
				continue;
			}
			if (size[0] != glow.texture().width() || size[1] != glow.texture().height()) {
				ValidationProblems.report("A glow layer is " + glow.texture().width() + "x" + glow.texture().height()
						+ " but its texture is " + size[0] + "x" + size[1]);
			}
			targets.put(DynamicGlowLayer.hash(glow.texture()), new int[] {glow.texture().width(), glow.texture().height()});
		}
		for (DynamicTextureAnimation animation : animations) {
			int[] size = targets.get(animation.target());
			if (size == null) {
				ValidationProblems.report("A texture animation targets a texture this " + kind + " does not draw; build it "
						+ "with DynamicTextureAnimation.of/strip(<the exact texture or glow layer>, ...)");
				continue;
			}
			if (size[0] != animation.width() || size[1] != animation.height()) {
				ValidationProblems.report("Animation frames are " + animation.width() + "x" + animation.height()
						+ " but the animated texture is " + size[0] + "x" + size[1]);
			}
		}
	}

	/** Hash to size of every texture a definition draws, including its worn armor sheet. */
	public static Map<String, int[]> textureSizes(DynamicContentDefinition definition) {
		return textureSizes(definition.textureHash(), definition.texture(), definition.armorDisplayTextureHash(),
				definition.blockModel(), definition.entityModel(), definition.itemVisuals(), definition.armorGeometry());
	}

	static Map<String, int[]> textureSizes(String textureHash, DynamicTextureSpec texture, String armorDisplayTextureHash,
			DynamicBlockModel blockModel, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicArmorGeometry armorGeometry) {
		Map<String, int[]> sizes = new HashMap<>();
		if (texture != null && textureHash != null) put(sizes, textureHash, texture);
		addModelTextures(sizes, blockModel, entityModel, itemVisuals, armorGeometry);
		if (armorDisplayTextureHash != null) {
			sizes.put(armorDisplayTextureHash,
					new int[] {DynamicArmorDisplayTextureSpec.WIDTH, DynamicArmorDisplayTextureSpec.HEIGHT});
		}
		return sizes;
	}

	/** The same for content still being generated (hashes are computed from the specs). */
	public static Map<String, int[]> textureSizes(GeneratedContentSpec spec) {
		Map<String, int[]> sizes = new HashMap<>();
		try {
			if (spec.texture() != null) put(sizes, DynamicTextureAsset.sha256(spec.texture().renderPng()), spec.texture());
			if (spec.armorDisplayTexture() != null) {
				sizes.put(DynamicTextureAsset.sha256(spec.armorDisplayTexture().renderPng()),
						new int[] {DynamicArmorDisplayTextureSpec.WIDTH, DynamicArmorDisplayTextureSpec.HEIGHT});
			}
		} catch (IOException error) {
			throw new IllegalArgumentException("Could not encode a texture", error);
		}
		addModelTextures(sizes, spec.blockModel(), spec.entityModel(), spec.itemVisuals(), spec.armorGeometry());
		return sizes;
	}

	private static void addModelTextures(Map<String, int[]> sizes, DynamicBlockModel blockModel,
			DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals, DynamicArmorGeometry armorGeometry) {
		if (blockModel != null) for (DynamicBlockTexture texture : blockModel.textures()) put(sizes, texture.hash(), texture.texture());
		if (entityModel != null) for (DynamicBlockTexture texture : entityModel.textures()) put(sizes, texture.hash(), texture.texture());
		if (itemVisuals != null) {
			for (DynamicItemTexture state : itemVisuals.states()) put(sizes, state.hash(), state.texture());
			if (itemVisuals.heldModel() != null) put(sizes, itemVisuals.heldModel().skin().hash(), itemVisuals.heldModel().skin().texture());
		}
		if (armorGeometry != null && armorGeometry.skin() != null) {
			put(sizes, armorGeometry.skin().hash(), armorGeometry.skin().texture());
		}
	}

	private static void put(Map<String, int[]> sizes, String hash, DynamicTextureSpec texture) {
		sizes.put(hash, new int[] {texture.width(), texture.height()});
	}
}
