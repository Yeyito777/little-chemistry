package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.List;

/**
 * Thin cut-out plates drawn the way vanilla extrudes item sprites. A cuboid at most {@link #MAX_THICKNESS} pixel thick
 * whose broad faces have transparent texels is a sprite, not a box: its four narrow sides would otherwise sample strips
 * of the skin along the box bounds and show as a solid frame around the cut-out shape. Instead, the broad faces stay as
 * authored and the sides are replaced by one wall per texel edge of the broad faces' combined silhouette, so the edge
 * follows the shape, holes get walls, and empty space gets none. A wall on the box bounds keeps the colour authored on
 * that side's texel where it is visible; any other wall takes the colour of the texel it borders.
 *
 * <p>Side-independent: every renderer (rig ModelParts, legacy armor parts, block/entity elements) and every preview
 * twin calls this with its own faces, so the game and the AI's preview stay identical.
 */
public final class DynamicPlateExtrusion {
	/** Thickest cuboid, in its own pixels, treated as a plate; vanilla item sprites are one pixel thick. */
	public static final float MAX_THICKNESS = 1.0F;
	static final int MAX_CELLS = 256 * 256;
	static final int MAX_WALLS = 16384;
	private static final float EPSILON = 1.0E-4F;
	private static final float PLATE_SLACK = 2 * DynamicBoxShaping.FLUSH_LIFT * DynamicBoxShaping.MAX_LIFT_STEPS;

	private DynamicPlateExtrusion() {
	}

	/** Row-major ARGB pixels a face samples. */
	public record Texels(int width, int height, int[] argb) {
		public Texels {
			if (width < 1 || height < 1 || argb == null || argb.length != width * height) {
				throw new IllegalArgumentException("Texels need width*height ARGB pixels");
			}
		}

		public static Texels of(DynamicTextureSpec texture) {
			return new Texels(texture.width(), texture.height(), texture.argb());
		}

		int alpha(int x, int y) {
			if (x < 0 || y < 0 || x >= width || y >= height) return 0;
			return argb[y * width + x] >>> 24;
		}
	}

	/**
	 * One drawn face of an axis-aligned box: four corners (x,y,z each) in the box's own space and, in the same order,
	 * their texture coordinates in texels of {@code texture}. {@code tag} identifies the face to the caller.
	 */
	public record Face<T>(float[] positions, float[] texels, Texels texture, T tag) {
		public Face {
			if (positions == null || positions.length != 12 || texels == null || texels.length != 8 || texture == null) {
				throw new IllegalArgumentException("A face needs four corners, four texel coordinates and its texels");
			}
		}
	}

	/**
	 * A generated side wall: four corners wound like vanilla's faces ({@code (c1-c0) x (c3-c0)} points along the
	 * outward {@code normal}), the tag of the face whose texture it samples, and the sampled texel's centre as a
	 * normalized {@code (u, v)} shared by all four corners.
	 */
	public record Wall<T>(float[] positions, float[] normal, T source, float u, float v) {
	}

	/** The broad faces to keep drawing (in input order) and the walls that replace every narrow side. */
	public record Plate<T>(List<Face<T>> kept, List<Wall<T>> walls) {
	}

	/**
	 * Extrudes {@code faces} when they bound a thin plate whose broad faces have at least one transparent texel;
	 * otherwise returns null and the caller draws the box unchanged. Absent faces are simply missing from the list.
	 */
	public static <T> Plate<T> extrude(List<Face<T>> faces) {
		if (faces.isEmpty()) return null;
		float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
		float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (Face<T> face : faces) {
			for (int corner = 0; corner < 4; corner++) {
				for (int axis = 0; axis < 3; axis++) {
					float value = face.positions[corner * 3 + axis];
					min[axis] = Math.min(min[axis], value);
					max[axis] = Math.max(max[axis], value);
				}
			}
		}
		int thin = 0;
		for (int axis = 1; axis < 3; axis++) if (max[axis] - min[axis] < max[thin] - min[thin]) thin = axis;
		float thickness = max[thin] - min[thin];
		// A plate grown by a flush lift (DynamicBoxShaping.flushLifts) stays a plate.
		if (thickness <= EPSILON || thickness > MAX_THICKNESS + PLATE_SLACK) return null;
		for (int axis = 0; axis < 3; axis++) {
			if (axis != thin && max[axis] - min[axis] <= thickness + EPSILON) return null;
		}

		Face<T> low = null;
		Face<T> high = null;
		@SuppressWarnings("unchecked") Face<T>[] sides = new Face[6];
		for (Face<T> face : faces) {
			int axis = planeAxis(face.positions);
			if (axis < 0) return null;
			float coordinate = face.positions[axis];
			boolean atHigh;
			if (Math.abs(coordinate - min[axis]) <= EPSILON) atHigh = false;
			else if (Math.abs(coordinate - max[axis]) <= EPSILON) atHigh = true;
			else return null;
			if (axis == thin) {
				if (atHigh ? high != null : low != null) return null;
				if (atHigh) high = face;
				else low = face;
			} else {
				int slot = axis * 2 + (atHigh ? 1 : 0);
				if (sides[slot] != null) return null;
				sides[slot] = face;
			}
		}
		Face<T> primary = low != null ? low : high;
		Face<T> secondary = low != null ? high : null;
		if (primary == null) return null;
		Mapping primaryMap = Mapping.of(primary);
		if (primaryMap == null) return null;
		Mapping secondaryMap = secondary == null ? null : Mapping.of(secondary);
		if (secondaryMap == null) secondary = null;

		float[] us = boundaries(primary.texels, 0);
		float[] vs = boundaries(primary.texels, 1);
		int columns = us.length - 1;
		int rows = vs.length - 1;
		if (columns < 1 || rows < 1 || (long) columns * rows > MAX_CELLS) return null;

		boolean[] filled = new boolean[columns * rows];
		// Per cell: which face supplies its colour (0 primary, 1 secondary) and that face's texel.
		int[] ownFace = new int[columns * rows];
		int[] ownX = new int[columns * rows];
		int[] ownY = new int[columns * rows];
		boolean holes = false;
		float[] point = new float[3];
		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				int cell = row * columns + column;
				float cu = (us[column] + us[column + 1]) * 0.5F;
				float cv = (vs[row] + vs[row + 1]) * 0.5F;
				int px = (int) Math.floor(cu);
				int py = (int) Math.floor(cv);
				int alpha = primary.texture.alpha(px, py);
				ownX[cell] = px;
				ownY[cell] = py;
				if (alpha == 0) holes = true;
				if (secondary != null) {
					primaryMap.position(cu, cv, point);
					point[thin] = secondary.positions[thin];
					float[] uv = secondaryMap.texel(point);
					int sx = (int) Math.floor(uv[0]);
					int sy = (int) Math.floor(uv[1]);
					int secondaryAlpha = secondary.texture.alpha(sx, sy);
					if (secondaryAlpha == 0) holes = true;
					if (alpha == 0 && secondaryAlpha > 0) {
						ownFace[cell] = 1;
						ownX[cell] = sx;
						ownY[cell] = sy;
						alpha = secondaryAlpha;
					}
				}
				filled[cell] = alpha > 0;
			}
		}
		if (!holes) return null;

		Mapping[] sideMaps = new Mapping[6];
		for (int slot = 0; slot < 6; slot++) if (sides[slot] != null) sideMaps[slot] = Mapping.of(sides[slot]);
		List<Wall<T>> walls = new ArrayList<>();
		int[][] steps = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
		float[] a = new float[3];
		float[] b = new float[3];
		float[] from = new float[3];
		float[] to = new float[3];
		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				int cell = row * columns + column;
				if (!filled[cell]) continue;
				for (int[] step : steps) {
					int nc = column + step[0];
					int nr = row + step[1];
					boolean outside = nc < 0 || nr < 0 || nc >= columns || nr >= rows;
					if (!outside && filled[nr * columns + nc]) continue;
					float eu0, ev0, eu1, ev1;
					if (step[0] != 0) {
						eu0 = eu1 = step[0] < 0 ? us[column] : us[column + 1];
						ev0 = vs[row];
						ev1 = vs[row + 1];
					} else {
						ev0 = ev1 = step[1] < 0 ? vs[row] : vs[row + 1];
						eu0 = us[column];
						eu1 = us[column + 1];
					}
					primaryMap.position(eu0, ev0, a);
					primaryMap.position(eu1, ev1, b);
					// Outward: from this cell's centre across the edge (a texel-sized step, so it never degenerates).
					float cu = (us[column] + us[column + 1]) * 0.5F;
					float cv = (vs[row] + vs[row + 1]) * 0.5F;
					primaryMap.position(cu, cv, from);
					primaryMap.position(cu + step[0], cv + step[1], to);
					float[] normal = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
					normal[thin] = 0;
					float length = (float) Math.sqrt(normal[0] * normal[0] + normal[1] * normal[1] + normal[2] * normal[2]);
					if (length <= EPSILON) return null;
					for (int axis = 0; axis < 3; axis++) normal[axis] /= length;
					float[] corners = new float[12];
					set(corners, 0, a, thin, min[thin]);
					set(corners, 1, b, thin, min[thin]);
					set(corners, 2, b, thin, max[thin]);
					set(corners, 3, a, thin, max[thin]);
					if (windingDot(corners, normal) < 0) {
						float[] reversed = new float[12];
						for (int corner = 0; corner < 4; corner++) {
							System.arraycopy(corners, ((4 - corner) % 4) * 3, reversed, corner * 3, 3);
						}
						corners = reversed;
					}
					Wall<T> wall = outside ? boundaryWall(sides, sideMaps, corners, normal, thin, min, max) : null;
					if (wall == null) {
						Face<T> owner = ownFace[cell] == 0 ? primary : secondary;
						wall = new Wall<>(corners, normal, owner.tag,
								(ownX[cell] + 0.5F) / owner.texture.width, (ownY[cell] + 0.5F) / owner.texture.height);
					}
					walls.add(wall);
					if (walls.size() > MAX_WALLS) return null;
				}
			}
		}
		List<Face<T>> kept = new ArrayList<>(2);
		for (Face<T> face : faces) if (face == low || face == high) kept.add(face);
		return new Plate<>(List.copyOf(kept), List.copyOf(walls));
	}

	/** The authored side texel under a wall on the box bounds, when that side exists and is visible there. */
	private static <T> Wall<T> boundaryWall(Face<T>[] sides, Mapping[] sideMaps, float[] corners, float[] normal,
			int thin, float[] min, float[] max) {
		int axis = 0;
		for (int index = 1; index < 3; index++) if (Math.abs(normal[index]) > Math.abs(normal[axis])) axis = index;
		int slot = axis * 2 + (normal[axis] > 0 ? 1 : 0);
		Face<T> side = sides[slot];
		Mapping map = sideMaps[slot];
		if (side == null || map == null) return null;
		float[] center = new float[3];
		for (int index = 0; index < 3; index++) center[index] = (corners[index] + corners[6 + index]) * 0.5F;
		center[thin] = (min[thin] + max[thin]) * 0.5F;
		float[] uv = map.texel(center);
		float[] us = boundaries(side.texels, 0);
		float[] vs = boundaries(side.texels, 1);
		int x = clamp((int) Math.floor(uv[0]), (int) Math.floor(us[0]), (int) Math.ceil(us[us.length - 1]) - 1);
		int y = clamp((int) Math.floor(uv[1]), (int) Math.floor(vs[0]), (int) Math.ceil(vs[vs.length - 1]) - 1);
		if (side.texture.alpha(x, y) == 0) return null;
		return new Wall<>(corners, normal, side.tag, (x + 0.5F) / side.texture.width, (y + 0.5F) / side.texture.height);
	}

	private static int clamp(int value, int low, int high) {
		return high < low ? low : Math.max(low, Math.min(high, value));
	}

	private static void set(float[] corners, int corner, float[] point, int thin, float value) {
		corners[corner * 3] = point[0];
		corners[corner * 3 + 1] = point[1];
		corners[corner * 3 + 2] = point[2];
		corners[corner * 3 + thin] = value;
	}

	private static float windingDot(float[] c, float[] normal) {
		float ax = c[3] - c[0], ay = c[4] - c[1], az = c[5] - c[2];
		float bx = c[9] - c[0], by = c[10] - c[1], bz = c[11] - c[2];
		return (ay * bz - az * by) * normal[0] + (az * bx - ax * bz) * normal[1] + (ax * by - ay * bx) * normal[2];
	}

	/** The axis all four corners share, or -1 for a face that is not axis-aligned. */
	private static int planeAxis(float[] positions) {
		int found = -1;
		for (int axis = 0; axis < 3; axis++) {
			float first = positions[axis];
			boolean flat = true;
			for (int corner = 1; corner < 4 && flat; corner++) flat = Math.abs(positions[corner * 3 + axis] - first) <= EPSILON;
			if (flat) {
				if (found >= 0) return -1;
				found = axis;
			}
		}
		return found;
	}

	/** Sorted texel-grid lines across a face's texture range: its two ends plus every whole texel between them. */
	private static float[] boundaries(float[] texels, int component) {
		float low = Float.MAX_VALUE;
		float high = -Float.MAX_VALUE;
		for (int corner = 0; corner < 4; corner++) {
			low = Math.min(low, texels[corner * 2 + component]);
			high = Math.max(high, texels[corner * 2 + component]);
		}
		if (high - low <= EPSILON) return new float[] {low};
		List<Float> lines = new ArrayList<>();
		lines.add(low);
		for (int line = (int) Math.floor(low) + 1; line < high - EPSILON; line++) {
			if (line > low + EPSILON) lines.add((float) line);
		}
		lines.add(high);
		float[] result = new float[lines.size()];
		for (int index = 0; index < result.length; index++) result[index] = lines.get(index);
		return result;
	}

	/** Affine map between a face's texel coordinates and its plane, solved from three of its corners. */
	private record Mapping(float[] origin, float u0, float v0, float[] alongU, float[] alongV) {
		static Mapping of(Face<?> face) {
			float[] p = face.positions;
			float[] t = face.texels;
			float du1 = t[2] - t[0], dv1 = t[3] - t[1];
			float du3 = t[6] - t[0], dv3 = t[7] - t[1];
			float determinant = du1 * dv3 - dv1 * du3;
			if (Math.abs(determinant) <= EPSILON) return null;
			float[] alongU = new float[3];
			float[] alongV = new float[3];
			for (int axis = 0; axis < 3; axis++) {
				float dp1 = p[3 + axis] - p[axis];
				float dp3 = p[9 + axis] - p[axis];
				alongU[axis] = (dp1 * dv3 - dp3 * dv1) / determinant;
				alongV[axis] = (dp3 * du1 - dp1 * du3) / determinant;
			}
			return new Mapping(new float[] {p[0], p[1], p[2]}, t[0], t[1], alongU, alongV);
		}

		void position(float u, float v, float[] out) {
			float du = u - u0;
			float dv = v - v0;
			for (int axis = 0; axis < 3; axis++) out[axis] = origin[axis] + alongU[axis] * du + alongV[axis] * dv;
		}

		float[] texel(float[] point) {
			float[] d = {point[0] - origin[0], point[1] - origin[1], point[2] - origin[2]};
			float uu = dot(alongU, alongU), vv = dot(alongV, alongV), uv = dot(alongU, alongV);
			float du = dot(d, alongU), dv = dot(d, alongV);
			float determinant = uu * vv - uv * uv;
			return new float[] {u0 + (du * vv - dv * uv) / determinant, v0 + (dv * uu - du * uv) / determinant};
		}

		private static float dot(float[] a, float[] b) {
			return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
		}
	}
}
