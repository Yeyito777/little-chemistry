package com.yeyito.littlechemistry.ai.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic headless software rasterizer for {@link PreviewMesh}: orthographic views, z-buffered double-sided
 * textured triangles, nearest-neighbour texels, alpha cutout plus blended translucent texels, and Minecraft-style
 * per-face shading. No GPU or AWT rendering is involved, so it runs on dedicated servers with identical pixels.
 */
public final class PreviewRenderer {
	/** Minecraft's cutout threshold: texels with alpha below 0.1 are discarded. */
	private static final int CUTOUT_ALPHA = 26;
	private static final float FILL = 0.84F;

	private PreviewRenderer() {
	}

	/**
	 * A camera direction. {@code yaw} 0 looks at the front (camera on -Z), 90 at the object's right side (+X), 180 at
	 * the back; positive {@code pitch} looks down from above.
	 */
	public record View(String label, float yaw, float pitch) {
	}

	public static final List<View> ENTITY_VIEWS = List.of(new View("front", 0, 8),
			new View("right side - front at right", 90, 8), new View("back", 180, 8), new View("three-quarter", 35, 25));
	/** Minecraft's inventory angle for block items (display rotation 30, 225, 0): north face on the left. */
	public static final View BLOCK_GUI_VIEW = new View("inventory", 315, 30);
	public static final List<View> BLOCK_VIEWS = List.of(new View("north+east above", 45, 30),
			new View("south+west above", 225, 30), new View("north", 0, 0), new View("below", 45, -35));

	/** Renders every view at one shared scale (so sizes compare) and lays them out in a labelled grid. */
	public static PreviewImage sheet(PreviewMesh mesh, List<View> views, int cell, int columns) {
		List<PreviewImage> cells = new ArrayList<>();
		float scale = Float.MAX_VALUE;
		List<float[]> bounds = new ArrayList<>();
		for (View view : views) {
			float[] box = projectedBounds(mesh, camera(view));
			bounds.add(box);
			float span = Math.max(box[1] - box[0], box[3] - box[2]);
			if (span > 0) scale = Math.min(scale, cell * FILL / span);
		}
		if (scale == Float.MAX_VALUE) scale = 1;
		for (int index = 0; index < views.size(); index++) {
			float[] box = bounds.get(index);
			PreviewImage image = render(mesh, views.get(index), cell, cell, scale,
					(box[0] + box[1]) / 2, (box[2] + box[3]) / 2);
			image.label(views.get(index).label(), 6, 6);
			cells.add(image);
		}
		return PreviewImage.grid(cells, columns);
	}

	/** Renders one view; {@code scale} is pixels per model pixel and (centerX, centerY) the projected image centre. */
	public static PreviewImage render(PreviewMesh mesh, View view, int width, int height, float scale,
			float centerX, float centerY) {
		return render(mesh, view, width, height, scale, centerX, centerY, PreviewImage.BACKGROUND);
	}

	/** {@link #render(PreviewMesh, View, int, int, float, float, float)} over a chosen background colour. */
	public static PreviewImage render(PreviewMesh mesh, View view, int width, int height, float scale,
			float centerX, float centerY, int background) {
		PreviewImage image = new PreviewImage(width, height, background);
		float[] depth = new float[width * height];
		java.util.Arrays.fill(depth, Float.POSITIVE_INFINITY);
		float[][] camera = camera(view);
		float[] screen = new float[12];
		// Opaque texels first with depth writes, then translucent texels blended over them (unsorted, like a cheap
		// translucent layer); fully transparent texels are discarded.
		for (int pass = 0; pass < 2; pass++) for (PreviewQuad quad : mesh.quads()) {
			PreviewTexture texture = mesh.textures().get(quad.texture());
			for (int corner = 0; corner < 4; corner++) {
				float x = quad.xyz()[corner * 3], y = quad.xyz()[corner * 3 + 1], z = quad.xyz()[corner * 3 + 2];
				screen[corner * 3] = width / 2F + (dot(camera[0], x, y, z) - centerX) * scale;
				screen[corner * 3 + 1] = height / 2F - (dot(camera[1], x, y, z) - centerY) * scale;
				screen[corner * 3 + 2] = dot(camera[2], x, y, z);
			}
			float light = quad.shade() ? shade(quad.xyz()) : 1;
			float[] uvBounds = uvBounds(quad.uv());
			triangle(image, depth, screen, quad.uv(), 0, 1, 2, texture, light, uvBounds, pass == 1);
			triangle(image, depth, screen, quad.uv(), 0, 2, 3, texture, light, uvBounds, pass == 1);
		}
		return image;
	}

	/**
	 * Perspective render of a mesh in camera space (x right, y up, looking down -Z, any unit), as the game draws the
	 * first-person view; {@code verticalFov} in degrees (Minecraft draws held items at 70).
	 */
	public static PreviewImage renderPerspective(PreviewMesh mesh, int width, int height, float verticalFov,
			int background) {
		PreviewImage image = new PreviewImage(width, height, background);
		float[] depth = new float[width * height];
		java.util.Arrays.fill(depth, Float.POSITIVE_INFINITY);
		float focal = (float) (height / 2.0 / Math.tan(Math.toRadians(verticalFov / 2.0)));
		float[] screen = new float[12];
		for (int pass = 0; pass < 2; pass++) for (PreviewQuad quad : mesh.quads()) {
			PreviewTexture texture = mesh.textures().get(quad.texture());
			boolean visible = true;
			for (int corner = 0; corner < 4; corner++) {
				float x = quad.xyz()[corner * 3], y = quad.xyz()[corner * 3 + 1], z = quad.xyz()[corner * 3 + 2];
				if (z > -1e-3F) {
					visible = false;
					break;
				}
				screen[corner * 3] = width / 2F + x / -z * focal;
				screen[corner * 3 + 1] = height / 2F - y / -z * focal;
				screen[corner * 3 + 2] = -z;
			}
			if (!visible) continue;
			float light = quad.shade() ? shade(quad.xyz()) : 1;
			float[] uvBounds = uvBounds(quad.uv());
			triangle(image, depth, screen, quad.uv(), 0, 1, 2, texture, light, uvBounds, pass == 1);
			triangle(image, depth, screen, quad.uv(), 0, 2, 3, texture, light, uvBounds, pass == 1);
		}
		return image;
	}

	private static void triangle(PreviewImage image, float[] depth, float[] screen, float[] uv, int a, int b, int c,
			PreviewTexture texture, float light, float[] uvBounds, boolean translucentPass) {
		float ax = screen[a * 3], ay = screen[a * 3 + 1], az = screen[a * 3 + 2];
		float bx = screen[b * 3], by = screen[b * 3 + 1], bz = screen[b * 3 + 2];
		float cx = screen[c * 3], cy = screen[c * 3 + 1], cz = screen[c * 3 + 2];
		float area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
		if (Math.abs(area) < 1e-6F) return;
		int minX = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx))));
		int maxX = Math.min(image.width() - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
		int minY = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy))));
		int maxY = Math.min(image.height() - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
		float inverse = 1 / area;
		for (int py = minY; py <= maxY; py++) {
			float sy = py + 0.5F;
			for (int px = minX; px <= maxX; px++) {
				float sx = px + 0.5F;
				float wa = ((bx - sx) * (cy - sy) - (by - sy) * (cx - sx)) * inverse;
				float wb = ((cx - sx) * (ay - sy) - (cy - sy) * (ax - sx)) * inverse;
				float wc = 1 - wa - wb;
				if (wa < 0 || wb < 0 || wc < 0) continue;
				float z = wa * az + wb * bz + wc * cz;
				int index = py * image.width() + px;
				if (z >= depth[index]) continue;
				float u = wa * uv[a * 2] + wb * uv[b * 2] + wc * uv[c * 2];
				float v = wa * uv[a * 2 + 1] + wb * uv[b * 2 + 1] + wc * uv[c * 2 + 1];
				// Keep samples inside the face's own UV rectangle so edges never bleed into a neighbouring UV island.
				u = Math.min(Math.max(u, uvBounds[0]), uvBounds[1]);
				v = Math.min(Math.max(v, uvBounds[2]), uvBounds[3]);
				int texel = texture.sample(u, v);
				int alpha = texel >>> 24;
				if (alpha < CUTOUT_ALPHA || (alpha == 255) == translucentPass) continue;
				if (translucentPass) {
					image.set(px, py, PreviewImage.blend(image.get(px, py), lit(texel, light), alpha));
				} else {
					depth[index] = z;
					image.set(px, py, lit(texel, light));
				}
			}
		}
	}

	private static float[] uvBounds(float[] uv) {
		float minU = Math.min(Math.min(uv[0], uv[2]), Math.min(uv[4], uv[6]));
		float maxU = Math.max(Math.max(uv[0], uv[2]), Math.max(uv[4], uv[6]));
		float minV = Math.min(Math.min(uv[1], uv[3]), Math.min(uv[5], uv[7]));
		float maxV = Math.max(Math.max(uv[1], uv[3]), Math.max(uv[5], uv[7]));
		float epsilon = 1e-3F;
		return new float[] {minU, Math.max(minU, maxU - epsilon), minV, Math.max(minV, maxV - epsilon)};
	}

	/** Minecraft's block shading: up 1.0, north/south 0.8, east/west 0.6, down 0.5, blended for rotated faces. */
	static float shade(float[] xyz) {
		float ux = xyz[3] - xyz[0], uy = xyz[4] - xyz[1], uz = xyz[5] - xyz[2];
		float vx = xyz[9] - xyz[0], vy = xyz[10] - xyz[1], vz = xyz[11] - xyz[2];
		float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
		float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (length < 1e-6F) return 1;
		nx /= length;
		ny /= length;
		nz /= length;
		return nx * nx * 0.6F + nz * nz * 0.8F + ny * ny * (ny > 0 ? 1.0F : 0.5F);
	}

	private static int lit(int argb, float light) {
		int red = Math.min(255, Math.round((argb >> 16 & 255) * light));
		int green = Math.min(255, Math.round((argb >> 8 & 255) * light));
		int blue = Math.min(255, Math.round((argb & 255) * light));
		return 0xFF000000 | red << 16 | green << 8 | blue;
	}

	/** Rows: screen right, screen up, view direction (depth grows away from the camera). */
	static float[][] camera(View view) {
		double yaw = Math.toRadians(view.yaw());
		double pitch = Math.toRadians(view.pitch());
		float px = (float) (StrictMath.sin(yaw) * StrictMath.cos(pitch));
		float py = (float) StrictMath.sin(pitch);
		float pz = (float) (-StrictMath.cos(yaw) * StrictMath.cos(pitch));
		float[] forward = {-px, -py, -pz};
		float[] right = normalize(new float[] {-forward[2], 0, forward[0]});
		if (Float.isNaN(right[0])) right = new float[] {-1, 0, 0};
		float[] up = {right[1] * forward[2] - right[2] * forward[1], right[2] * forward[0] - right[0] * forward[2],
				right[0] * forward[1] - right[1] * forward[0]};
		return new float[][] {right, up, forward};
	}

	private static float[] projectedBounds(PreviewMesh mesh, float[][] camera) {
		float[] box = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
		for (PreviewQuad quad : mesh.quads()) for (int corner = 0; corner < 4; corner++) {
			float x = quad.xyz()[corner * 3], y = quad.xyz()[corner * 3 + 1], z = quad.xyz()[corner * 3 + 2];
			float sx = dot(camera[0], x, y, z);
			float sy = dot(camera[1], x, y, z);
			box[0] = Math.min(box[0], sx);
			box[1] = Math.max(box[1], sx);
			box[2] = Math.min(box[2], sy);
			box[3] = Math.max(box[3], sy);
		}
		if (box[0] > box[1]) return new float[] {0, 0, 0, 0};
		return box;
	}

	private static float dot(float[] axis, float x, float y, float z) {
		return axis[0] * x + axis[1] * y + axis[2] * z;
	}

	private static float[] normalize(float[] vector) {
		float length = (float) Math.sqrt(vector[0] * vector[0] + vector[1] * vector[1] + vector[2] * vector[2]);
		return new float[] {vector[0] / length, vector[1] / length, vector[2] / length};
	}
}
