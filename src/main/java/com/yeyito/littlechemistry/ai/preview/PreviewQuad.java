package com.yeyito.littlechemistry.ai.preview;

/**
 * One textured quad (drawn double-sided).
 *
 * @param xyz     four corners as x,y,z triples in model pixels (16 = one block), +Y up, the object's front facing -Z
 *                (north), so a block model's own 0..16 space is used unchanged
 * @param uv      four corners as u,v pairs in texel coordinates of {@code texture} (0..width, 0..height, v down)
 * @param texture key into {@link PreviewMesh#textures()}
 * @param shade   Minecraft-style per-face shading; false renders full-bright
 */
public record PreviewQuad(float[] xyz, float[] uv, String texture, boolean shade) {
	public PreviewQuad {
		if (xyz == null || xyz.length != 12 || uv == null || uv.length != 8) {
			throw new IllegalArgumentException("Preview quads need 4 xyz corners and 4 uv corners");
		}
		if (texture == null) throw new IllegalArgumentException("Preview quad texture is required");
	}
}
