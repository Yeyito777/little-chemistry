package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.content.DynamicPlateExtrusion.Face;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion.Plate;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion.Texels;

import java.util.ArrayList;
import java.util.List;

/**
 * How one textured box is drawn, shared by every box renderer (rig cubes, armor parts and vanilla-shaped armor, block
 * and entity elements) and their preview twins so the game and the AI's preview stay identical. Three corrections to
 * drawing the six faces as authored:
 * <ul>
 * <li><b>Floating caps.</b> An end face painted out to all four edges none of whose neighbours has paint on the edge they
 * share, while some neighbour's paint does reach one of its own edges, is hidden: the paint around it stops short, so
 * it would float detached in the air (a short sleeve's painted hand-level cap). Vanilla-style textures paint sides to
 * the edge, so their caps stay; sprites with a transparent margin on every face (an apple on each side of a cube) are
 * left alone.</li>
 * <li><b>Coplanar sides.</b> The two broad faces of a box thinner than {@link #MIN_SEPARATION} share (nearly) one
 * plane and, under render types that do not cull back faces (armor), z-fight. Each is moved out along its own
 * normal so they are {@link #MIN_SEPARATION} apart; from either side the face on that side wins, as culling would.</li>
 * <li><b>Thin cut-out plates</b> are extruded per texel ({@link DynamicPlateExtrusion}).</li>
 * <li><b>Flush boxes.</b> Across boxes sharing one space (a rig bone's cubes), {@link #flushLifts} grows a box lying
 * flush inside a larger box's face so it draws over it.</li>
 * </ul>
 */
public final class DynamicBoxShaping {
	/** Least distance, in the box's own pixels, kept between a box's two opposite faces. */
	public static final float MIN_SEPARATION = 0.05F;
	/** Growth, in pixels, of a box lying flush inside a larger box's face, per step of stacking. */
	public static final float FLUSH_LIFT = 0.025F;
	static final int MAX_LIFT_STEPS = 4;
	private static final int MAX_LIFT_BOXES = 256;
	private static final float EPSILON = 1.0E-4F;

	private DynamicBoxShaping() {
	}

	/**
	 * The faces to draw (a subset of {@code faces} in input order, some possibly moved) and any plate walls, or null
	 * when the box draws exactly as given. Faces are those of one axis-aligned box in its own space; absent faces are
	 * missing from the list.
	 */
	public static <T> Plate<T> shape(List<Face<T>> faces) {
		if (faces.isEmpty()) return null;
		boolean[] hidden = floatingCaps(faces);
		float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
		float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (Face<T> face : faces) {
			for (int corner = 0; corner < 4; corner++) {
				for (int axis = 0; axis < 3; axis++) {
					float value = face.positions()[corner * 3 + axis];
					min[axis] = Math.min(min[axis], value);
					max[axis] = Math.max(max[axis], value);
				}
			}
		}
		int thin = 0;
		for (int axis = 1; axis < 3; axis++) if (max[axis] - min[axis] < max[thin] - min[thin]) thin = axis;
		float thickness = max[thin] - min[thin];

		List<Face<T>> drawn = faces;
		List<DynamicPlateExtrusion.Wall<T>> walls = List.of();
		boolean changed = false;
		if (thickness < MIN_SEPARATION - EPSILON) {
			float push = (MIN_SEPARATION - thickness) * 0.5F;
			drawn = new ArrayList<>(faces.size());
			for (Face<T> face : faces) {
				float sign = outwardSign(face, thin, min[thin], max[thin], thickness);
				if (sign == 0) {
					drawn.add(face);
					continue;
				}
				float[] moved = face.positions().clone();
				for (int corner = 0; corner < 4; corner++) moved[corner * 3 + thin] += sign * push;
				drawn.add(new Face<>(moved, face.texels(), face.texture(), face.tag()));
				changed = true;
			}
		} else {
			Plate<T> plate = DynamicPlateExtrusion.extrude(faces);
			if (plate != null) {
				// The plate's kept faces are the very input instances, so its narrow sides hide by index.
				for (int index = 0; index < faces.size(); index++) {
					if (!plate.kept().contains(faces.get(index))) hidden[index] = true;
				}
				walls = plate.walls();
				changed = true;
			}
		}
		List<Face<T>> result = new ArrayList<>(drawn.size());
		for (int index = 0; index < drawn.size(); index++) {
			if (hidden[index]) changed = true;
			else result.add(drawn.get(index));
		}
		return changed ? new Plate<>(List.copyOf(result), walls) : null;
	}

	/**
	 * Per box ({minX, minY, minZ, maxX, maxY, maxZ}, all in one space), how far to grow it so a box lying flush inside
	 * a larger box's face (same plane, same facing, overlapping) draws over that face rather than z-fighting it. The
	 * smaller box (by volume; the later one on a tie) wins; a box flush on a lifted box goes one step further, up to
	 * {@link #MAX_LIFT_STEPS}. Growing the whole box keeps it closed and leaves its UVs untouched.
	 */
	public static float[] flushLifts(List<float[]> boxes) {
		int count = boxes.size();
		float[] result = new float[count];
		if (count < 2 || count > MAX_LIFT_BOXES) return result;
		Integer[] order = new Integer[count];
		float[] volume = new float[count];
		for (int index = 0; index < count; index++) {
			order[index] = index;
			float[] box = boxes.get(index);
			volume[index] = (box[3] - box[0]) * (box[4] - box[1]) * (box[5] - box[2]);
		}
		// Largest first; on equal volume the earlier box is underneath.
		java.util.Arrays.sort(order, (a, b) -> volume[a] != volume[b] ? Float.compare(volume[b], volume[a]) : a - b);
		int[] steps = new int[count];
		for (int i = 1; i < count; i++) {
			float[] top = boxes.get(order[i]);
			for (int j = 0; j < i; j++) {
				if (steps[order[j]] + 1 <= steps[order[i]] || !flush(top, boxes.get(order[j]))) continue;
				steps[order[i]] = Math.min(MAX_LIFT_STEPS, steps[order[j]] + 1);
			}
		}
		for (int index = 0; index < count; index++) result[index] = steps[index] * FLUSH_LIFT;
		return result;
	}

	/** Whether some face of {@code a} lies in the plane of the same-facing face of {@code b} with overlapping area. */
	private static boolean flush(float[] a, float[] b) {
		float[] overlap = new float[3];
		for (int axis = 0; axis < 3; axis++) {
			overlap[axis] = Math.min(a[axis + 3], b[axis + 3]) - Math.max(a[axis], b[axis]);
		}
		for (int axis = 0; axis < 3; axis++) {
			int u = (axis + 1) % 3;
			int v = (axis + 2) % 3;
			if (overlap[u] <= EPSILON || overlap[v] <= EPSILON) continue;
			if (Math.abs(a[axis] - b[axis]) <= EPSILON || Math.abs(a[axis + 3] - b[axis + 3]) <= EPSILON) return true;
		}
		return false;
	}

	/**
	 * Per face, whether it is a floating cap: it closes an end of the box (it is perpendicular to the box's longest
	 * extent, so never a broad face such as a wheel's disc), its paint reaches all four of its edges (a solid cap, not a
	 * sprite with a margin), no non-degenerate neighbour (a face sharing exactly one edge) has paint on the edge it shares with it,
	 * and some neighbour has paint on at least one of its own edges (the box is painted around it, just not up to it).
	 */
	public static boolean[] floatingCaps(List<? extends Face<?>> faces) {
		int count = faces.size();
		boolean[] result = new boolean[count];
		boolean[] usable = new boolean[count];
		// Per face, which of its four edges (corner i to i+1) have paint just inside them.
		boolean[][] edges = new boolean[count][4];
		boolean[] anchored = new boolean[count];
		for (int index = 0; index < count; index++) {
			Face<?> face = faces.get(index);
			usable[index] = !degenerate(face);
			if (!usable[index]) continue;
			for (int corner = 0; corner < 4; corner++) {
				edges[index][corner] = edgePainted(face, corner, (corner + 1) % 4);
				anchored[index] |= edges[index][corner];
			}
		}
		float[] extent = extent(faces);
		float longest = Math.max(extent[0], Math.max(extent[1], extent[2]));
		for (int index = 0; index < count; index++) {
			if (!usable[index] || !edges[index][0] || !edges[index][1] || !edges[index][2] || !edges[index][3]) continue;
			Face<?> face = faces.get(index);
			int axis = planeAxis(face.positions());
			if (axis < 0 || extent[axis] < longest - EPSILON) continue;
			boolean evidence = false;
			boolean touching = false;
			for (int other = 0; other < count && !touching; other++) {
				if (other == index || !usable[other]) continue;
				Face<?> neighbour = faces.get(other);
				int[] shared = sharedEdge(neighbour, face);
				if (shared == null) continue;
				if (anchored[other]) evidence = true;
				int edge = shared[1] == (shared[0] + 1) % 4 ? shared[0] : shared[1];
				if (edges[other][edge]) touching = true;
			}
			result[index] = evidence && !touching;
		}
		return result;
	}


	private static float[] extent(List<? extends Face<?>> faces) {
		float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
		float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (Face<?> face : faces) {
			for (int corner = 0; corner < 4; corner++) {
				for (int axis = 0; axis < 3; axis++) {
					min[axis] = Math.min(min[axis], face.positions()[corner * 3 + axis]);
					max[axis] = Math.max(max[axis], face.positions()[corner * 3 + axis]);
				}
			}
		}
		return new float[] {max[0] - min[0], max[1] - min[1], max[2] - min[2]};
	}

	/** The axis all four corners share, or -1 for a face that is not axis-aligned. */
	private static int planeAxis(float[] p) {
		for (int axis = 0; axis < 3; axis++) {
			boolean flat = true;
			for (int corner = 1; corner < 4 && flat; corner++) flat = Math.abs(p[corner * 3 + axis] - p[axis]) <= EPSILON;
			if (flat) return axis;
		}
		return -1;
	}

	/** +1/-1 when the face lies on the box's thin axis and faces its max/min side; 0 otherwise. */
	private static float outwardSign(Face<?> face, int thin, float min, float max, float thickness) {
		float[] p = face.positions();
		for (int corner = 1; corner < 4; corner++) if (Math.abs(p[corner * 3 + thin] - p[thin]) > EPSILON) return 0;
		if (degenerate(face)) return 0;
		if (thickness > EPSILON) return Math.abs(p[thin] - max) < Math.abs(p[thin] - min) ? 1 : -1;
		float ax = p[3] - p[0], ay = p[4] - p[1], az = p[5] - p[2];
		float bx = p[9] - p[0], by = p[10] - p[1], bz = p[11] - p[2];
		float[] normal = {ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
		return normal[thin] > 0 ? 1 : normal[thin] < 0 ? -1 : 0;
	}

	private static boolean degenerate(Face<?> face) {
		float[] p = face.positions();
		float[] t = face.texels();
		float a = length(p[3] - p[0], p[4] - p[1], p[5] - p[2]);
		float b = length(p[9] - p[0], p[10] - p[1], p[11] - p[2]);
		float tu = Math.max(Math.max(t[0], t[2]), Math.max(t[4], t[6])) - Math.min(Math.min(t[0], t[2]), Math.min(t[4], t[6]));
		float tv = Math.max(Math.max(t[1], t[3]), Math.max(t[5], t[7])) - Math.min(Math.min(t[1], t[3]), Math.min(t[5], t[7]));
		return a <= EPSILON || b <= EPSILON || tu <= EPSILON || tv <= EPSILON;
	}

	private static float length(float x, float y, float z) {
		return (float) Math.sqrt(x * x + y * y + z * z);
	}

	/** Corner indices {a, b} of {@code face} it shares with {@code other} when they share exactly one edge, else null. */
	private static int[] sharedEdge(Face<?> face, Face<?> other) {
		int first = -1;
		int second = -1;
		for (int corner = 0; corner < 4; corner++) {
			boolean match = false;
			for (int theirs = 0; theirs < 4 && !match; theirs++) match = same(face.positions(), corner, other.positions(), theirs);
			if (!match) continue;
			if (first < 0) first = corner;
			else if (second < 0) second = corner;
			else return null;
		}
		if (second < 0 || (second - first != 1 && second - first != 3)) return null;
		return new int[] {first, second};
	}

	private static boolean same(float[] a, int i, float[] b, int j) {
		return Math.abs(a[i * 3] - b[j * 3]) <= EPSILON && Math.abs(a[i * 3 + 1] - b[j * 3 + 1]) <= EPSILON
				&& Math.abs(a[i * 3 + 2] - b[j * 3 + 2]) <= EPSILON;
	}

	/** Texel range [low, high) a face's texture rect covers along one component. */
	private static int[] range(float[] texels, int component) {
		float low = Float.MAX_VALUE;
		float high = -Float.MAX_VALUE;
		for (int corner = 0; corner < 4; corner++) {
			low = Math.min(low, texels[corner * 2 + component]);
			high = Math.max(high, texels[corner * 2 + component]);
		}
		int from = (int) Math.floor(low + EPSILON);
		int to = (int) Math.ceil(high - EPSILON);
		return new int[] {from, Math.max(from + 1, to)};
	}

	/** Whether the row (or column) of texels just inside the face's edge between corners a and b has any paint. */
	private static boolean edgePainted(Face<?> face, int a, int b) {
		float[] t = face.texels();
		float ua = t[a * 2], va = t[a * 2 + 1], ub = t[b * 2], vb = t[b * 2 + 1];
		int[] us = range(t, 0);
		int[] vs = range(t, 1);
		Texels texture = face.texture();
		if (Math.abs(ua - ub) >= Math.abs(va - vb)) {
			float v = (va + vb) * 0.5F;
			int row = inner(v, t, 1);
			int from = Math.max(us[0], (int) Math.floor(Math.min(ua, ub) + EPSILON));
			int to = Math.min(us[1], (int) Math.ceil(Math.max(ua, ub) - EPSILON));
			for (int x = from; x < Math.max(from + 1, to); x++) if (texture.alpha(x, row) != 0) return true;
		} else {
			float u = (ua + ub) * 0.5F;
			int column = inner(u, t, 0);
			int from = Math.max(vs[0], (int) Math.floor(Math.min(va, vb) + EPSILON));
			int to = Math.min(vs[1], (int) Math.ceil(Math.max(va, vb) - EPSILON));
			for (int y = from; y < Math.max(from + 1, to); y++) if (texture.alpha(column, y) != 0) return true;
		}
		return false;
	}

	/** The texel index just inside the rect from an edge line at {@code value}. */
	private static int inner(float value, float[] texels, int component) {
		float low = Float.MAX_VALUE;
		float high = -Float.MAX_VALUE;
		for (int corner = 0; corner < 4; corner++) {
			low = Math.min(low, texels[corner * 2 + component]);
			high = Math.max(high, texels[corner * 2 + component]);
		}
		boolean atLow = Math.abs(value - low) <= Math.abs(value - high);
		int index = (int) Math.floor(value + (atLow ? 0.5F : -0.5F));
		return Math.max((int) Math.floor(low + EPSILON), Math.min(index, (int) Math.ceil(high - EPSILON) - 1));
	}
}
