package com.yeyito.littlechemistry.ai.preview;

import java.util.List;
import java.util.Map;

/**
 * Format-neutral input of the headless preview renderer: textured quads plus the textures they reference. Any model
 * format renders by adapting into this; {@link PreviewMeshBuilder} supplies pivots/rotations and Minecraft cuboid UVs.
 */
public record PreviewMesh(List<PreviewQuad> quads, Map<String, PreviewTexture> textures) {
	public PreviewMesh {
		quads = List.copyOf(quads);
		textures = Map.copyOf(textures);
		for (PreviewQuad quad : quads) {
			if (!textures.containsKey(quad.texture())) {
				throw new IllegalArgumentException("Preview quad refers to unknown texture: " + quad.texture());
			}
		}
	}
}
