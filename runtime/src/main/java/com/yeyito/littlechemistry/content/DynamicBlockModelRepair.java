package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Deterministic repair of the two model defects that need no judgement, run on every generated block model (and on
 * catalog blocks by command):
 * <ul>
 * <li><b>z-fighting</b>: two element faces in one plane, facing the same way and overlapping, flicker in game. The
 * smaller face (the later one on a tie) is moved {@value #NUDGE} px outward so it draws in front; when that would
 * leave the element bounds the other face is set back instead.</li>
 * <li><b>stretched texels</b>: a face whose uv crops a region out of the face's proportions (by
 * {@value #STRETCH_LIMIT}x or more) draws its texels as bars. The uv is re-cropped at 16 texture pixels per block
 * around the old window's centre, on whole texels; a face too big for the texture at that scale keeps square texels
 * at the largest scale that fits. A re-crop that would keep under {@value #MIN_KEPT} of the old window's area is not
 * made (a whole picture squeezed onto a small face needs a texture of its own, which takes the AI).</li>
 * </ul>
 * The thresholds and exemptions follow the cube tool's {@code check} so it confirms the result independently.
 */
public final class DynamicBlockModelRepair {
	/** Outward step for a flickering face: 0.1 px holds from far away (0.01 px flickers from about 23 blocks). */
	public static final float NUDGE = 0.1F;
	public static final float STRETCH_LIMIT = 1.55F;
	/** A re-crop must keep at least this share of the old uv window's area, or the face is left as it is. */
	public static final float MIN_KEPT = 0.5F;
	private static final int PASSES = 4;
	private static final float PLANE_EPSILON = 0.002F;
	private static final float MIN_OVERLAP_AREA = 0.01F;

	private DynamicBlockModelRepair() {
	}

	/** What a repair changed: element/face notes in authoring terms, for logs and the generation preview. */
	public record Report(int zFightPairs, int stretchedFaces, List<String> notes) {
		public static final Report NONE = new Report(0, 0, List.of());

		public boolean changed() {
			return zFightPairs > 0 || stretchedFaces > 0;
		}

		Report plus(Report other) {
			List<String> all = new ArrayList<>(notes);
			all.addAll(other.notes);
			return new Report(zFightPairs + other.zFightPairs, stretchedFaces + other.stretchedFaces, List.copyOf(all));
		}
	}

	public record Result<T>(T value, Report report) {
	}

	/** The block model with its elements repaired (textures, faces, rig unchanged). */
	public static Result<DynamicBlockModel> repair(DynamicBlockModel model) {
		if (model == null || model.elements().isEmpty()) return new Result<>(model, Report.NONE);
		Result<List<DynamicBlockModelElement>> elements = repairElements(model.elements(), sizes(model), "");
		if (!elements.report().changed()) return new Result<>(model, Report.NONE);
		return new Result<>(new DynamicBlockModel(model.textures(), model.particleTexture(), model.faces(),
				elements.value(), model.rig()), elements.report());
	}

	/** Every cell of every assembly variant repaired on its own (cells are separate cuboid lists). */
	public static Result<DynamicBlockAssembly> repair(DynamicBlockAssembly assembly, DynamicBlockModel model) {
		if (assembly == null || model == null) return new Result<>(assembly, Report.NONE);
		Function<String, int[]> sizes = sizes(model);
		Report report = Report.NONE;
		List<DynamicBlockAssemblyVariant> variants = new ArrayList<>();
		for (DynamicBlockAssemblyVariant variant : assembly.variants()) {
			List<DynamicBlockAssemblyCell> cells = new ArrayList<>();
			for (int index = 0; index < variant.cells().size(); index++) {
				DynamicBlockAssemblyCell cell = variant.cells().get(index);
				Result<List<DynamicBlockModelElement>> elements = repairElements(cell.elements(), sizes,
						"assembly " + variant.id() + " cell " + index + " ");
				report = report.plus(elements.report());
				cells.add(elements.report().changed() ? new DynamicBlockAssemblyCell(cell.offsetX(), cell.offsetY(),
						cell.offsetZ(), elements.value()) : cell);
			}
			variants.add(new DynamicBlockAssemblyVariant(variant.id(), cells));
		}
		return report.changed() ? new Result<>(new DynamicBlockAssembly(variants), report)
				: new Result<>(assembly, Report.NONE);
	}

	/** A definition with its block model and assembly repaired; the same instance when nothing needed it. */
	public static Result<DynamicContentDefinition> repair(DynamicContentDefinition definition) {
		DynamicBlockModel model = definition.blockModel();
		if (model == null) return new Result<>(definition, Report.NONE);
		Result<DynamicBlockModel> repairedModel = repair(model);
		DynamicBlockProperties block = definition.block();
		Result<DynamicBlockAssembly> repairedAssembly = block == null ? new Result<>(null, Report.NONE)
				: repair(block.assembly(), model);
		Report report = repairedModel.report().plus(repairedAssembly.report());
		if (!report.changed()) return new Result<>(definition, Report.NONE);
		Map<String, Object> replace = new java.util.HashMap<>();
		replace.put("blockModel", repairedModel.value());
		if (repairedAssembly.report().changed()) {
			replace.put("block", DynamicRecordCopies.with(block, Map.of("assembly", repairedAssembly.value())));
		}
		return new Result<>(DynamicRecordCopies.with(definition, replace), report);
	}

	/** A generated spec with its block model and assembly repaired; the same instance when nothing needed it. */
	public static Result<GeneratedContentSpec> repair(GeneratedContentSpec spec) {
		DynamicBlockModel model = spec.blockModel();
		if (model == null) return new Result<>(spec, Report.NONE);
		Result<DynamicBlockModel> repairedModel = repair(model);
		DynamicBlockProperties block = spec.block();
		Result<DynamicBlockAssembly> repairedAssembly = block == null ? new Result<>(null, Report.NONE)
				: repair(block.assembly(), model);
		Report report = repairedModel.report().plus(repairedAssembly.report());
		if (!report.changed()) return new Result<>(spec, Report.NONE);
		Map<String, Object> replace = new java.util.HashMap<>();
		replace.put("blockModel", repairedModel.value());
		if (repairedAssembly.report().changed()) {
			replace.put("block", DynamicRecordCopies.with(block, Map.of("assembly", repairedAssembly.value())));
		}
		return new Result<>(DynamicRecordCopies.with(spec, replace), report);
	}

	/** Texture id to {width, height} in pixels. */
	private static Function<String, int[]> sizes(DynamicBlockModel model) {
		Map<String, int[]> sizes = new java.util.HashMap<>();
		for (DynamicBlockTexture texture : model.textures()) {
			List<String> rows = texture.texture().rows();
			int keyWidth = texture.texture().palette().size() > DynamicTextureSpec.SINGLE_KEY_COLORS ? 2 : 1;
			sizes.put(texture.id(), new int[] {rows.getFirst().length() / keyWidth, rows.size()});
		}
		return id -> sizes.getOrDefault(id, new int[] {16, 16});
	}

	static Result<List<DynamicBlockModelElement>> repairElements(List<DynamicBlockModelElement> input,
			Function<String, int[]> sizes, String where) {
		List<DynamicBlockModelElement> elements = new ArrayList<>(input);
		List<String> notes = new ArrayList<>();
		int stretched = 0;
		for (int index = 0; index < elements.size(); index++) {
			DynamicBlockModelElement element = elements.get(index);
			EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(element.faces());
			boolean changed = false;
			for (Map.Entry<Direction, DynamicBlockModelFace> entry : element.faces().entrySet()) {
				DynamicBlockUv fixed = unstretched(element, entry.getKey(), entry.getValue(),
						sizes.apply(entry.getValue().texture()));
				if (fixed == null) continue;
				faces.put(entry.getKey(), new DynamicBlockModelFace(entry.getValue().texture(), fixed));
				notes.add(where + "element " + index + " " + entry.getKey().getSerializedName() + " face: uv re-cropped to "
						+ "16 px per block (texels were stretched)");
				stretched++;
				changed = true;
			}
			if (changed) elements.set(index, copy(element, element.fromX(), element.fromY(), element.fromZ(),
					element.toX(), element.toY(), element.toZ(), faces));
		}
		int pairs = 0;
		for (int pass = 0; pass < PASSES; pass++) {
			List<Fight> fights = fights(elements, sizes);
			if (fights.isEmpty()) break;
			Set<Long> moved = new HashSet<>();
			for (Fight fight : fights) {
				long keyA = key(fight.a().element(), fight.a().direction());
				long keyB = key(fight.b().element(), fight.b().direction());
				if (moved.contains(keyA) || moved.contains(keyB)) continue;
				FaceGeometry front = fight.a().area() < fight.b().area() ? fight.a()
						: fight.b().area() < fight.a().area() ? fight.b()
						: fight.a().element() > fight.b().element() ? fight.a() : fight.b();
				FaceGeometry back = front == fight.a() ? fight.b() : fight.a();
				DynamicBlockModelElement pushed = move(elements.get(front.element()), front.direction(), NUDGE);
				String what;
				if (pushed != null) {
					elements.set(front.element(), pushed);
					moved.add(key(front.element(), front.direction()));
					what = "element " + front.element() + " " + front.direction().getSerializedName() + " face moved "
							+ NUDGE + " px out";
				} else {
					DynamicBlockModelElement recessed = move(elements.get(back.element()), back.direction(), -NUDGE);
					if (recessed == null) continue;
					elements.set(back.element(), recessed);
					moved.add(key(back.element(), back.direction()));
					what = "element " + back.element() + " " + back.direction().getSerializedName() + " face set "
							+ NUDGE + " px back";
				}
				notes.add(where + what + " (it fought element " + back.element() + "'s face in one plane)");
				pairs++;
			}
		}
		return new Result<>(List.copyOf(elements), new Report(pairs, stretched, List.copyOf(notes)));
	}

	private static long key(int element, Direction direction) {
		return (long) element * 8 + direction.ordinal();
	}

	// ---------------------------------------------------------------- stretched texels

	/** The re-cropped uv of a stretched face, or null when the face is fine (or exempt, like cube's check). */
	static DynamicBlockUv unstretched(DynamicBlockModelElement element, Direction direction, DynamicBlockModelFace face,
			int[] size) {
		float[] extent = drawnExtent(element, direction);
		float width = extent[0], height = extent[1];
		if (width < 3 || height < 3) return null; // thin bars and small bits: vanilla squeezes these too
		DynamicBlockUv uv = face.uv() != null ? face.uv() : DynamicElementPlates.autoUv(direction, element.fromX(),
				element.fromY(), element.fromZ(), element.toX(), element.toY(), element.toZ());
		float spanU = Math.abs(uv.u1() - uv.u0()), spanV = Math.abs(uv.v1() - uv.v0());
		int textureWidth = size[0], textureHeight = size[1];
		// One texel row or column painted across the face: a flat colour on purpose.
		if (spanU * textureWidth / 16 <= 1.01F || spanV * textureHeight / 16 <= 1.01F) return null;
		float densityU = spanU * textureWidth / width, densityV = spanV * textureHeight / height;
		if (Math.max(densityU, densityV) / Math.min(densityU, densityV) < STRETCH_LIMIT) return null;
		float targetU = 16 * width / textureWidth, targetV = 16 * height / textureHeight;
		float scale = Math.min(1, Math.min(16 / targetU, 16 / targetV));
		targetU *= scale;
		targetV *= scale;
		float[] u = window(uv.u0(), uv.u1(), targetU, textureWidth);
		float[] v = window(uv.v0(), uv.v1(), targetV, textureHeight);
		// A crop keeping under half the old window loses the picture (a ring becomes broken bars): leave it to the AI.
		if (Math.abs(u[1] - u[0]) * Math.abs(v[1] - v[0]) < MIN_KEPT * spanU * spanV) return null;
		return new DynamicBlockUv(u[0], v[0], u[1], v[1]);
	}

	/** A span-long window around the old one's centre, starting on a whole texel, inside 0..16, same direction. */
	private static float[] window(float from, float to, float span, int texels) {
		float texel = 16.0F / texels;
		float centre = (from + to) / 2;
		float start = Math.round((centre - span / 2) / texel) * texel;
		start = Math.max(0, Math.min(16 - span, start));
		float end = Math.min(16, start + span);
		return to >= from ? new float[] {start, end} : new float[] {end, start};
	}

	/** The face's size as drawn (u extent, v extent) in pixels, rotation rescale included. */
	private static float[] drawnExtent(DynamicBlockModelElement element, Direction direction) {
		Vector3f[] corners = corners(element, direction);
		return new float[] {corners[0].distance(corners[1]) * 16, corners[0].distance(corners[3]) * 16};
	}

	// ---------------------------------------------------------------- z-fighting

	record FaceGeometry(int element, Direction direction, Vector3f[] corners, Vector3f normal, float plane, float area,
			float[] uvs, String texture) {
	}

	record Fight(FaceGeometry a, FaceGeometry b) {
	}

	/** Every pair of faces in one plane, facing one way, overlapping and painting different texels. */
	static List<Fight> fights(List<DynamicBlockModelElement> elements, Function<String, int[]> sizes) {
		List<FaceGeometry> faces = new ArrayList<>();
		for (int index = 0; index < elements.size(); index++) {
			DynamicBlockModelElement element = elements.get(index);
			for (Map.Entry<Direction, DynamicBlockModelFace> entry : element.faces().entrySet()) {
				faces.add(geometry(index, element, entry.getKey(), entry.getValue()));
			}
		}
		List<Fight> fights = new ArrayList<>();
		for (int i = 0; i < faces.size(); i++) {
			FaceGeometry a = faces.get(i);
			for (int j = i + 1; j < faces.size(); j++) {
				FaceGeometry b = faces.get(j);
				if (a.element() == b.element()) continue;
				if (a.normal().dot(b.normal()) < 0.9999F || Math.abs(a.plane() - b.plane()) > PLANE_EPSILON) continue;
				List<float[]> overlap = overlap(a, b);
				if (overlap == null || area(overlap) < MIN_OVERLAP_AREA) continue;
				if (sameTexels(a, b, overlap, sizes)) continue;
				fights.add(new Fight(a, b));
			}
		}
		return fights;
	}

	private static FaceGeometry geometry(int index, DynamicBlockModelElement element, Direction direction,
			DynamicBlockModelFace face) {
		Vector3f[] corners = corners(element, direction);
		Vector3f normal = new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[3]).sub(corners[0]));
		// corners run clockwise seen from outside, so the cross product points inward
		normal.negate().normalize();
		float area = corners[0].distance(corners[1]) * corners[0].distance(corners[3]) * 256;
		DynamicBlockUv uv = face.uv() != null ? face.uv() : DynamicElementPlates.autoUv(direction, element.fromX(),
				element.fromY(), element.fromZ(), element.toX(), element.toY(), element.toZ());
		return new FaceGeometry(index, direction, corners, normal, normal.dot(corners[0]) * 16, area,
				new float[] {uv.u0(), uv.v0(), uv.u1(), uv.v1()}, face.texture());
	}

	/**
	 * The face's corners in block units (0..1), rotation applied: top-left, top-right, bottom-right, bottom-left as
	 * seen from outside, which is where uv (u0,v0), (u1,v0), (u1,v1), (u0,v1) land (vanilla's default crop).
	 */
	static Vector3f[] corners(DynamicBlockModelElement e, Direction direction) {
		float x0 = e.fromX(), y0 = e.fromY(), z0 = e.fromZ(), x1 = e.toX(), y1 = e.toY(), z1 = e.toZ();
		float[][] points = switch (direction) {
			case NORTH -> new float[][] {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
			case SOUTH -> new float[][] {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
			case WEST -> new float[][] {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
			case EAST -> new float[][] {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
			case UP -> new float[][] {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
			case DOWN -> new float[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}};
		};
		Matrix4f transform = e.rotation() == null ? null : e.rotation().transform();
		Vector3f[] corners = new Vector3f[4];
		for (int k = 0; k < 4; k++) {
			corners[k] = new Vector3f(points[k][0] / 16, points[k][1] / 16, points[k][2] / 16);
			if (transform != null) transform.transformPosition(corners[k]);
		}
		return corners;
	}

	/** The overlap of two coplanar convex quads, as a polygon in the plane's 2D coordinates (pixels), or null. */
	private static List<float[]> overlap(FaceGeometry a, FaceGeometry b) {
		Vector3f n = a.normal();
		Vector3f axisU = Math.abs(n.x) < 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		axisU.sub(new Vector3f(n).mul(n.dot(axisU))).normalize();
		Vector3f axisV = new Vector3f(n).cross(axisU);
		List<float[]> subject = project(a.corners(), axisU, axisV);
		List<float[]> clip = project(b.corners(), axisU, axisV);
		if (signedArea(subject) < 0) java.util.Collections.reverse(subject);
		if (signedArea(clip) < 0) java.util.Collections.reverse(clip);
		List<float[]> output = subject;
		for (int k = 0; k < clip.size() && !output.isEmpty(); k++) {
			float[] p = clip.get(k), q = clip.get((k + 1) % clip.size());
			List<float[]> input = output;
			output = new ArrayList<>();
			for (int m = 0; m < input.size(); m++) {
				float[] current = input.get(m), previous = input.get((m + input.size() - 1) % input.size());
				boolean currentIn = side(p, q, current) >= -1e-6F, previousIn = side(p, q, previous) >= -1e-6F;
				if (currentIn) {
					if (!previousIn) output.add(intersect(p, q, previous, current));
					output.add(current);
				} else if (previousIn) {
					output.add(intersect(p, q, previous, current));
				}
			}
		}
		return output.size() < 3 ? null : output;
	}

	private static List<float[]> project(Vector3f[] corners, Vector3f axisU, Vector3f axisV) {
		List<float[]> points = new ArrayList<>(4);
		for (Vector3f corner : corners) points.add(new float[] {corner.dot(axisU) * 16, corner.dot(axisV) * 16});
		return points;
	}

	private static float side(float[] p, float[] q, float[] r) {
		return (q[0] - p[0]) * (r[1] - p[1]) - (q[1] - p[1]) * (r[0] - p[0]);
	}

	private static float[] intersect(float[] p, float[] q, float[] a, float[] b) {
		float da = side(p, q, a), db = side(p, q, b);
		float t = da / (da - db);
		return new float[] {a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])};
	}

	private static float signedArea(List<float[]> polygon) {
		float sum = 0;
		for (int k = 0; k < polygon.size(); k++) {
			float[] p = polygon.get(k), q = polygon.get((k + 1) % polygon.size());
			sum += p[0] * q[1] - q[0] * p[1];
		}
		return sum / 2;
	}

	private static float area(List<float[]> polygon) {
		return Math.abs(signedArea(polygon));
	}

	/** Same texture and the same texel at every overlap corner: drawing either gives the same pixels. */
	private static boolean sameTexels(FaceGeometry a, FaceGeometry b, List<float[]> overlap,
			Function<String, int[]> sizes) {
		if (!a.texture().equals(b.texture())) return false;
		int[] size = sizes.apply(a.texture());
		float tolerance = 16.0F / Math.max(size[0], size[1]) * 0.25F;
		Vector3f n = a.normal();
		Vector3f axisU = Math.abs(n.x) < 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		axisU.sub(new Vector3f(n).mul(n.dot(axisU))).normalize();
		Vector3f axisV = new Vector3f(n).cross(axisU);
		for (float[] point : overlap) {
			// back to 3D on the plane
			Vector3f p = new Vector3f(axisU).mul(point[0] / 16).add(new Vector3f(axisV).mul(point[1] / 16))
					.add(new Vector3f(n).mul(a.plane() / 16));
			float[] ua = uvAt(a, p), ub = uvAt(b, p);
			if (Math.abs(ua[0] - ub[0]) > tolerance || Math.abs(ua[1] - ub[1]) > tolerance) return false;
		}
		return true;
	}

	private static float[] uvAt(FaceGeometry face, Vector3f point) {
		Vector3f origin = face.corners()[0];
		Vector3f across = new Vector3f(face.corners()[1]).sub(origin), down = new Vector3f(face.corners()[3]).sub(origin);
		Vector3f relative = new Vector3f(point).sub(origin);
		float s = relative.dot(across) / across.lengthSquared(), t = relative.dot(down) / down.lengthSquared();
		float[] uv = face.uvs();
		return new float[] {uv[0] + s * (uv[2] - uv[0]), uv[1] + t * (uv[3] - uv[1])};
	}

	/** The element with one face moved along its outward normal (negative: inward), or null if that is not legal. */
	static DynamicBlockModelElement move(DynamicBlockModelElement e, Direction direction, float amount) {
		float x0 = e.fromX(), y0 = e.fromY(), z0 = e.fromZ(), x1 = e.toX(), y1 = e.toY(), z1 = e.toZ();
		switch (direction) {
			case NORTH -> z0 -= amount;
			case SOUTH -> z1 += amount;
			case WEST -> x0 -= amount;
			case EAST -> x1 += amount;
			case DOWN -> y0 -= amount;
			case UP -> y1 += amount;
		}
		float min = DynamicBlockModelElement.MIN_COORDINATE, max = DynamicBlockModelElement.MAX_COORDINATE;
		if (x0 < min || y0 < min || z0 < min || x1 > max || y1 > max || z1 > max) return null;
		if (x1 - x0 < 0.01F || y1 - y0 < 0.01F || z1 - z0 < 0.01F) return null;
		DynamicBlockModelElement moved = copy(e, x0, y0, z0, x1, y1, z1, e.faces());
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Map.Entry<Direction, DynamicBlockModelFace> entry : e.faces().entrySet()) {
			DynamicBlockModelFace face = entry.getValue();
			if (face.uv() == null) {
				// The default crop follows the element's coordinates, so its texels stay where they were in the block.
				faces.put(entry.getKey(), face);
				continue;
			}
			// An explicit uv is carried along: the same texel stays at the same place, the new strip extends it.
			FaceGeometry before = geometry(0, e, entry.getKey(), face);
			Vector3f[] after = corners(moved, entry.getKey());
			float[] start = uvAt(before, after[0]), end = uvAt(before, after[2]);
			boolean inside = true;
			for (float value : new float[] {start[0], start[1], end[0], end[1]}) inside &= value >= -1e-4F && value <= 16.0001F;
			if (!inside || Math.abs(start[0] - end[0]) < 1e-4F || Math.abs(start[1] - end[1]) < 1e-4F) {
				faces.put(entry.getKey(), face);
				continue;
			}
			faces.put(entry.getKey(), new DynamicBlockModelFace(face.texture(), new DynamicBlockUv(clamp(start[0]),
					clamp(start[1]), clamp(end[0]), clamp(end[1]))));
		}
		return copy(e, x0, y0, z0, x1, y1, z1, faces);
	}

	private static float clamp(float value) {
		return Math.max(0, Math.min(16, Math.round(value * 1000) / 1000.0F));
	}

	private static DynamicBlockModelElement copy(DynamicBlockModelElement e, float x0, float y0, float z0, float x1,
			float y1, float z1, Map<Direction, DynamicBlockModelFace> faces) {
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, e.collision(), faces, e.rotation());
	}
}
