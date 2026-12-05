package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runtime visual model: named texture assets, preset-model face materials, optional custom cuboids, and an optional
 * animated {@link DynamicBlockRig} whose skin is one of the textures.
 */
public record DynamicBlockModel(
		List<DynamicBlockTexture> textures,
		String particleTexture,
		Map<Direction, DynamicBlockModelFace> faces,
		List<DynamicBlockModelElement> elements,
		DynamicBlockRig rig
) {
	/** State variants ({@code <id>_active}, {@code _open}, ...) are textures too; the shared pixel budget is the real bound. */
	public static final int MAX_TEXTURES = 64;
	/**
	 * Elements render every frame through the block-entity renderer from a mesh cached per model, so this bounds
	 * per-block vertex cost: 256 replayed elements cost about what 64 did before the cache.
	 */
	public static final int MAX_ELEMENTS = 256;

	public DynamicBlockModel {
		textures = List.copyOf(textures);
		elements = List.copyOf(elements);
		if (textures.isEmpty()) throw new IllegalArgumentException("Block models require 1-" + MAX_TEXTURES + " textures");
		if (textures.size() > MAX_TEXTURES) {
			ValidationProblems.report("Block models require 1-" + MAX_TEXTURES + " textures; this one has " + textures.size());
		}
		if (elements.size() > MAX_ELEMENTS) {
			ValidationProblems.report("Custom block models may have at most " + MAX_ELEMENTS + " elements; this one has "
					+ elements.size());
		}
		Set<String> textureIds = new HashSet<>();
		for (DynamicBlockTexture texture : textures) {
			if (!textureIds.add(texture.id())) throw new IllegalArgumentException("Duplicate block model texture ID: " + texture.id());
		}
		if (!textureIds.contains(particleTexture)) {
			throw new IllegalArgumentException("Block particle texture must refer to a declared model texture");
		}
		EnumMap<Direction, DynamicBlockModelFace> copiedFaces = new EnumMap<>(Direction.class);
		copiedFaces.putAll(faces);
		for (Direction direction : Direction.values()) {
			DynamicBlockModelFace face = copiedFaces.get(direction);
			if (face == null) throw new IllegalArgumentException("Block model is missing its " + direction.getSerializedName() + " default face");
			validateTextureReference(face, textureIds);
		}
		faces = Collections.unmodifiableMap(copiedFaces);
		for (DynamicBlockModelElement element : elements) {
			for (DynamicBlockModelFace face : element.faces().values()) validateTextureReference(face, textureIds);
		}
		if (rig != null && !textures.contains(rig.skin())) {
			throw new IllegalArgumentException("Block rig skin '" + rig.skin().id() + "' must be one of the model's textures");
		}
	}

	public DynamicBlockModel(List<DynamicBlockTexture> textures, String particleTexture,
			Map<Direction, DynamicBlockModelFace> faces, List<DynamicBlockModelElement> elements) {
		this(textures, particleTexture, faces, elements, null);
	}

	/**
	 * Same model with moving parts: adds (or replaces) the rig's skin among the textures under its id. Null removes the
	 * rig and keeps the textures.
	 */
	public DynamicBlockModel withRig(DynamicBlockRig value) {
		if (value == null) return new DynamicBlockModel(textures, particleTexture, faces, elements, null);
		List<DynamicBlockTexture> next = new java.util.ArrayList<>();
		for (DynamicBlockTexture texture : textures) if (!texture.id().equals(value.skin().id())) next.add(texture);
		next.add(value.skin());
		return new DynamicBlockModel(next, particleTexture, faces, elements, value);
	}

	public DynamicBlockTexture texture(String id) {
		for (DynamicBlockTexture texture : textures) if (texture.id().equals(id)) return texture;
		throw new IllegalArgumentException("Unknown block model texture: " + id);
	}

	public DynamicBlockTexture findTexture(String id) {
		for (DynamicBlockTexture texture : textures) if (texture.id().equals(id)) return texture;
		return null;
	}

	/** IDs actually assigned to faces; state-variant assets need not themselves be assigned to a face. */
	public Set<String> referencedTextureIds() {
		Set<String> result = new HashSet<>();
		faces.values().forEach(face -> result.add(face.texture()));
		for (DynamicBlockModelElement element : elements) {
			element.faces().values().forEach(face -> result.add(face.texture()));
		}
		return Set.copyOf(result);
	}

	public DynamicBlockTexture particleTextureAsset() {
		return texture(particleTexture);
	}

	public Set<String> textureHashes() {
		return textures.stream().map(DynamicBlockTexture::hash).collect(java.util.stream.Collectors.toUnmodifiableSet());
	}

	public void validateFor(DynamicBlockShape shape) {
		if (shape == DynamicBlockShape.CUSTOM && elements.isEmpty()) {
			throw new IllegalArgumentException("Custom block models require at least one cuboid element");
		}
		if (shape != DynamicBlockShape.CUSTOM && !elements.isEmpty()) {
			throw new IllegalArgumentException("Cuboid elements are used only with shape=custom");
		}
		// Every alpha is legal: blocks render through the block-entity pipeline, textures with semi-transparent pixels
		// draw translucent (glass, water) while the rest stay cutout, and only fully opaque faces hide fluid beside them.
	}

	private static void validateTextureReference(DynamicBlockModelFace face, Set<String> textureIds) {
		if (!textureIds.contains(face.texture())) {
			throw new IllegalArgumentException("Block model face refers to unknown texture: " + face.texture());
		}
	}
}
