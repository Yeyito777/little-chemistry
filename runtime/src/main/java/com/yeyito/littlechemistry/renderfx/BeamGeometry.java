package com.yeyito.littlechemistry.renderfx;

import com.yeyito.littlechemistry.content.DynamicBeamKind;
import com.yeyito.littlechemistry.content.DynamicBeamStyle;

import java.util.ArrayList;
import java.util.List;

/**
 * The shapes of beams, arcs and ropes as polylines (xyz triples), with no Minecraft types so they can be tested and
 * previewed. Ends stay pinned to the endpoints; displacement fades in and out along the line.
 */
public final class BeamGeometry {
	private BeamGeometry() {
	}

	/** One polyline and its width scale (branches are thinner). */
	public record Strand(double[] points, float widthScale, float alphaScale) {
		public int size() {
			return points.length / 3;
		}
	}

	/**
	 * The strands of a beam/arc/rope from {@code a} to {@code b} at {@code seconds}, for a beam started with
	 * {@code seed}. Arcs return the main bolt then its branches.
	 */
	public static List<Strand> strands(DynamicBeamStyle style, double[] a, double[] b, double seconds, int seed) {
		List<Strand> result = new ArrayList<>(3);
		int segments = Math.max(1, style.segments());
		double dx = b[0] - a[0];
		double dy = b[1] - a[1];
		double dz = b[2] - a[2];
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double[][] basis = perpendiculars(dx, dy, dz, length);
		double[] points = new double[(segments + 1) * 3];
		switch (style.kind()) {
			case ARC -> {
				long fork = style.wobbleSpeed() <= 0 ? 0 : (long) Math.floor(seconds * style.wobbleSpeed());
				double amplitude = style.wobble() * Math.max(0.35, Math.min(1.5, Math.sqrt(length) * 0.5));
				for (int index = 0; index <= segments; index++) {
					double t = index / (double) segments;
					double envelope = Math.sin(Math.PI * t);
					double u = random(seed, fork, index, 0) * amplitude * envelope;
					double v = random(seed, fork, index, 1) * amplitude * envelope;
					set(points, index, a, dx, dy, dz, t, basis, u, v);
				}
				result.add(new Strand(points, 1.0F, 1.0F));
				int branches = segments >= 4 ? 2 : 0;
				for (int branch = 0; branch < branches; branch++) {
					int from = 1 + (int) Math.floor(Math.abs(random(seed, fork, 100 + branch, 2)) * (segments - 2));
					int steps = Math.max(2, segments / 3);
					double[] start = {points[from * 3], points[from * 3 + 1], points[from * 3 + 2]};
					double reach = length * 0.3;
					double side = random(seed, fork, 200 + branch, 3);
					double lift = random(seed, fork, 300 + branch, 4);
					double[] end = {
							start[0] + (dx / Math.max(1e-6, length)) * reach * 0.6 + (basis[0][0] * side + basis[1][0] * lift) * reach * 0.6,
							start[1] + (dy / Math.max(1e-6, length)) * reach * 0.6 + (basis[0][1] * side + basis[1][1] * lift) * reach * 0.6,
							start[2] + (dz / Math.max(1e-6, length)) * reach * 0.6 + (basis[0][2] * side + basis[1][2] * lift) * reach * 0.6};
					double[] branchPoints = new double[(steps + 1) * 3];
					double bx = end[0] - start[0];
					double by = end[1] - start[1];
					double bz = end[2] - start[2];
					double branchLength = Math.sqrt(bx * bx + by * by + bz * bz);
					double[][] branchBasis = perpendiculars(bx, by, bz, branchLength);
					for (int index = 0; index <= steps; index++) {
						double t = index / (double) steps;
						double jag = index == 0 ? 0 : amplitude * 0.5 * (1 - t * 0.5);
						set(branchPoints, index, start, bx, by, bz, t, branchBasis,
								random(seed, fork, 400 + branch * 50 + index, 5) * jag,
								random(seed, fork, 400 + branch * 50 + index, 6) * jag);
					}
					result.add(new Strand(branchPoints, 0.55F, 0.8F));
				}
				return result;
			}
			case ROPE -> {
				double sway = style.wobble() * Math.sin(seconds * style.wobbleSpeed() * Math.PI * 2 + (seed & 1023) * 0.01);
				// Sway is horizontal: across the rope and level with the ground when the rope is not vertical.
				double horizontal = Math.sqrt(dx * dx + dz * dz);
				double swayX = horizontal < 1e-6 ? 1 : -dz / horizontal;
				double swayZ = horizontal < 1e-6 ? 0 : dx / horizontal;
				for (int index = 0; index <= segments; index++) {
					double t = index / (double) segments;
					double envelope = 4 * t * (1 - t);
					points[index * 3] = a[0] + dx * t + swayX * sway * envelope;
					points[index * 3 + 1] = a[1] + dy * t - style.sag() * envelope;
					points[index * 3 + 2] = a[2] + dz * t + swayZ * sway * envelope;
				}
			}
			default -> {
				double phase = (seed & 4095) * 0.013;
				for (int index = 0; index <= segments; index++) {
					double t = index / (double) segments;
					double envelope = Math.sin(Math.PI * t);
					double x = t * Math.max(1, length) * 0.7 + seconds * style.wobbleSpeed();
					double u = style.wobble() * envelope * (Math.sin(x * 1.7 + phase) * 0.6 + Math.sin(x * 3.1 + phase * 2) * 0.4);
					double v = style.wobble() * envelope * (Math.cos(x * 1.3 + phase * 3) * 0.6 + Math.sin(x * 2.7 + phase) * 0.4);
					set(points, index, a, dx, dy, dz, t, basis, u, v);
				}
			}
		}
		result.add(new Strand(points, 1.0F, 1.0F));
		return result;
	}

	public static boolean isTrail(DynamicBeamStyle style) {
		return style.kind() == DynamicBeamKind.TRAIL;
	}

	/** Two unit vectors perpendicular to the direction (and to each other). */
	public static double[][] perpendiculars(double dx, double dy, double dz, double length) {
		if (length < 1e-9) return new double[][] {{1, 0, 0}, {0, 0, 1}};
		double x = dx / length;
		double y = dy / length;
		double z = dz / length;
		// Cross with up unless nearly vertical.
		double ux = 0;
		double uy = 1;
		double uz = 0;
		if (Math.abs(y) > 0.9) {
			ux = 1;
			uy = 0;
		}
		double px = y * uz - z * uy;
		double py = z * ux - x * uz;
		double pz = x * uy - y * ux;
		double pl = Math.sqrt(px * px + py * py + pz * pz);
		px /= pl;
		py /= pl;
		pz /= pl;
		double qx = y * pz - z * py;
		double qy = z * px - x * pz;
		double qz = x * py - y * px;
		return new double[][] {{px, py, pz}, {qx, qy, qz}};
	}

	private static void set(double[] points, int index, double[] a, double dx, double dy, double dz, double t,
			double[][] basis, double u, double v) {
		points[index * 3] = a[0] + dx * t + basis[0][0] * u + basis[1][0] * v;
		points[index * 3 + 1] = a[1] + dy * t + basis[0][1] * u + basis[1][1] * v;
		points[index * 3 + 2] = a[2] + dz * t + basis[0][2] * u + basis[1][2] * v;
	}

	/** Deterministic -1..1 noise for a beam seed, fork index, point index and channel. */
	public static double random(int seed, long fork, int index, int channel) {
		long value = seed * 0x9E3779B97F4A7C15L ^ fork * 0xC2B2AE3D27D4EB4FL ^ (long) index * 0x165667B19E3779F9L
				^ (long) channel * 0x27D4EB2F165667C5L;
		value ^= value >>> 33;
		value *= 0xFF51AFD7ED558CCDL;
		value ^= value >>> 33;
		value *= 0xC4CEB9FE1A85EC53L;
		value ^= value >>> 33;
		return ((value >>> 11) / (double) (1L << 53)) * 2 - 1;
	}

	/**
	 * Fade multiplier for a beam {@code ageTicks} old that lives {@code durationTicks} (0 = until stopped) and fades
	 * over {@code fadeTicks} at both ends.
	 */
	public static float fade(double ageTicks, int durationTicks, int fadeTicks) {
		if (fadeTicks <= 0) return durationTicks > 0 && ageTicks >= durationTicks ? 0 : 1;
		double in = Math.min(1, ageTicks / fadeTicks);
		double out = durationTicks <= 0 ? 1 : Math.clamp((durationTicks - ageTicks) / fadeTicks, 0, 1);
		return (float) Math.max(0, Math.min(in, out));
	}

	/** Linear ARGB blend. */
	public static int lerpColor(int from, int to, double t) {
		double s = Math.clamp(t, 0, 1);
		int a = (int) Math.round((from >>> 24) + ((to >>> 24) - (from >>> 24)) * s);
		int r = (int) Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * s);
		int g = (int) Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * s);
		int b = (int) Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * s);
		return a << 24 | r << 16 | g << 8 | b;
	}

	/**
	 * A swung blade for slash trails: {@code [tipX, tipY, tipZ, innerX, innerY, innerZ]} for a holder whose eyes are at
	 * {@code eye}, looking along yaw/pitch (degrees, Minecraft convention), {@code progress} 0..1 through the swing. The
	 * blade sweeps from upper right to lower left in front of the eyes; {@code inner} is {@code band} blocks in from
	 * the tip.
	 */
	public static double[] swingBlade(double[] eye, float yawDegrees, float pitchDegrees, double progress, double band) {
		double yaw = Math.toRadians(yawDegrees);
		double pitch = Math.toRadians(pitchDegrees);
		double fx = -Math.sin(yaw) * Math.cos(pitch);
		double fy = -Math.sin(pitch);
		double fz = Math.cos(yaw) * Math.cos(pitch);
		double rx = -Math.cos(yaw);
		double rz = -Math.sin(yaw);
		// Up is perpendicular to forward and right.
		double ux = rz * fy;
		double uy = fz * rx - fx * rz;
		double uz = -rx * fy;
		double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
		ux /= ul;
		uy /= ul;
		uz /= ul;
		if (uy < 0) {
			ux = -ux;
			uy = -uy;
			uz = -uz;
		}
		double angle = Math.toRadians(70 - 180 * Math.clamp(progress, 0, 1));
		double c = Math.cos(angle);
		double s = Math.sin(angle);
		double dx = ux * c + rx * s * 0.9 + fx * 0.35;
		double dy = uy * c + fy * 0.35;
		double dz = uz * c + rz * s * 0.9 + fz * 0.35;
		double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
		dx /= dl;
		dy /= dl;
		dz /= dl;
		double px = eye[0] - ux * 0.3 + fx * 0.55;
		double py = eye[1] - uy * 0.3 + fy * 0.55;
		double pz = eye[2] - uz * 0.3 + fz * 0.55;
		double reach = 1.15;
		double inner = Math.max(0.05, reach - band);
		return new double[] {px + dx * reach, py + dy * reach, pz + dz * reach,
				px + dx * inner, py + dy * inner, pz + dz * inner};
	}
}
