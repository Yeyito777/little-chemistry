package com.yeyito.littlechemistry.weather;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Where a sky object sits and how it is shaded. {@link #parameters} packs an object for {@code core/weather_sky.fsh};
 * {@link #shade} is a CPU copy of that shader for headless previews, so what the model sees is what players see.
 */
public final class SkyGeometry {
	private static final float PI = (float) Math.PI;

	private SkyGeometry() {
	}

	/** 1 in full day, 0 at night, from the sky renderer's sun angle (radians, 0 at noon). */
	public static float daylight(float sunAngle) {
		return smoothstep(-0.15F, 0.25F, (float) Math.cos(sunAngle));
	}

	public static float visibility(DynamicSkyObject.Visibility visibility, float daylight) {
		return switch (visibility) {
			case ALWAYS -> 1;
			case NIGHT -> 1 - daylight;
			case DAY -> daylight;
		};
	}

	/** The base direction from elevation/azimuth (0 north = -Z, 90 east = +X). */
	public static Vector3f base(DynamicSkyObject object) {
		double el = Math.toRadians(object.elevation());
		double az = Math.toRadians(object.azimuth());
		return new Vector3f((float) (Math.sin(az) * Math.cos(el)), (float) Math.sin(el), (float) (-Math.cos(az) * Math.cos(el)));
	}

	/** World direction now; celestial motions turn about the same axis as the vanilla sun and stars. */
	public static Vector3f direction(DynamicSkyObject object, float sunAngle, float moonAngle, float starAngle, double ticks) {
		Vector3f base = base(object);
		float angle = switch (object.motion()) {
			case FIXED -> 0;
			case STARS -> starAngle - PI;
			case SUN -> sunAngle;
			case MOON -> moonAngle;
			case ORBIT -> (float) ((ticks / (object.orbitDays() * 24_000.0)) % 1.0 * Math.PI * 2);
		};
		if (angle == 0) return base;
		return new Matrix4f().rotationY(-PI / 2).rotateX(angle).rotateY(PI / 2).transformDirection(base);
	}

	public static Matrix4f parameters(DynamicSkyObject object, Vector3f direction, float seconds) {
		int kind = object.kind().ordinal();
		float size = (float) Math.toRadians(object.size());
		return new Matrix4f(
				direction.x, direction.y, direction.z, kind,
				red(object.color()), green(object.color()), blue(object.color()), size,
				red(object.secondary()), green(object.secondary()), blue(object.secondary()), object.glow(),
				object.phase(), object.pattern().ordinal(), object.rate(), (object.seed() % 997 + 997) % 997 * 0.731F);
	}

	public static float red(int rgb) {
		return rgb < 0 ? 1 : ((rgb >> 16) & 255) / 255F;
	}

	public static float green(int rgb) {
		return rgb < 0 ? 1 : ((rgb >> 8) & 255) / 255F;
	}

	public static float blue(int rgb) {
		return rgb < 0 ? 1 : (rgb & 255) / 255F;
	}

	// ---- CPU copy of core/weather_sky.fsh -------------------------------------------------------------------------

	/**
	 * Premultiplied {r, g, b, a} the shader would write for view direction {@code d} (normalized), or null where it
	 * discards. {@code strength} is the object's visibility x brightness.
	 */
	public static float[] shade(DynamicSkyObject object, Vector3f o, Vector3f d, float seconds, float strength) {
		Matrix4f m = parameters(object, o, seconds);
		int kind = object.kind().ordinal();
		float[] color = {m.m10(), m.m11(), m.m12()};
		float size = m.m13();
		float[] second = {m.m20(), m.m21(), m.m22()};
		float glow = m.m23();
		float phase = m.m30();
		int pattern = Math.round(m.m31());
		float rate = m.m32();
		float seed = m.m33();
		float time = seconds;
		Vector3f oo = new Vector3f(o).normalize();
		Vector3f up = Math.abs(oo.y) > 0.99F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		Vector3f t1 = new Vector3f(up).cross(oo).normalize();
		Vector3f t2 = new Vector3f(oo).cross(t1);
		float c = d.dot(oo);
		if (kind == 1) {
			if (d.y <= 0) return null;
			float el = (float) Math.asin(Math.clamp(d.y, -1, 1));
			float az = (float) Math.atan2(d.x, -d.z);
			float az0 = (float) Math.atan2(oo.x, -oo.z);
			float el0 = (float) Math.asin(Math.clamp(oo.y, -1, 1));
			float daz = mod(az - az0 + PI, 2 * PI) - PI;
			if (Math.abs(daz) > 1.7F) return null;
			float side = 1 - smoothstep(0.9F, 1.7F, Math.abs(daz));
			float total = 0;
			float[] col = new float[3];
			for (int layer = 0; layer < 2; layer++) {
				float lf = layer;
				float base = el0 - size * 0.5F + lf * size * 0.3F
						+ 0.07F * (float) Math.sin(daz * (2.5F + lf) + time * 0.15F * rate + seed + lf * 2)
						+ 0.05F * (fbm(daz * 1.7F + lf * 5, time * 0.04F * rate + seed) - 0.5F);
				float y = (el - base) / size;
				if (y < -0.1F || y > 1.4F) continue;
				float rays = fbm(daz * (26 + lf * 9) + (float) Math.sin(time * 0.25F * rate + daz * 4) * 0.6F,
						time * 0.08F * rate + seed * 3 + lf * 11);
				float vertical = smoothstep(-0.06F, 0.05F, y) * (float) Math.exp(-Math.max(y, 0) * 2.4F);
				float intensity = vertical * (0.25F + 1.1F * rays * rays) * side * (layer == 0 ? 1 : 0.6F);
				float mix = Math.clamp(y * 1.3F, 0, 1);
				for (int i = 0; i < 3; i++) col[i] += (color[i] + (second[i] - color[i]) * mix) * intensity;
				total += intensity;
			}
			if (total < 0.002F) return null;
			return new float[]{col[0] * 1.3F * strength, col[1] * 1.3F * strength, col[2] * 1.3F * strength, 0};
		}
		if (c <= 0.05F) return null;
		float px = d.dot(t1) / c;
		float py = d.dot(t2) / c;
		if (kind == 2) {
			float len = (float) Math.tan(size);
			float ang = phase * 2 * PI;
			float ax = (float) Math.sin(ang);
			float ay = (float) Math.cos(ang);
			float along = (px * ax + py * ay) / len;
			float across = (px * ay - py * ax) / len;
			if (along < -0.08F || along > 1.05F || Math.abs(across) > 0.25F) return null;
			float hr = (float) Math.hypot(px, py) / (len * 0.018F);
			float head = (float) Math.exp(-hr * hr) * 2 + glow * (float) Math.exp(-hr * 0.5F) * 0.25F;
			float tail = 0;
			if (along > 0) {
				float width = 0.012F + 0.11F * along;
				tail = (float) Math.exp(-Math.pow(across / width, 2)) * (1 - smoothstep(0.25F, 1, along))
						* (0.55F + 0.45F * fbm(along * 9 - time * 0.15F, across * 30 + seed));
			}
			if (head + tail < 0.002F) return null;
			return new float[]{(color[0] * head + second[0] * tail) * strength, (color[1] * head + second[1] * tail) * strength,
					(color[2] * head + second[2] * tail) * strength, 0};
		}
		if (kind == 3) {
			float perMinute = Math.max(rate, 1);
			float period = 8 * 60 / perMinute;
			float lifeFrac = Math.min(0.9F, 0.7F / period);
			float len = (float) Math.tan(size);
			float intensity = 0;
			for (int i = 0; i < 8; i++) {
				float tt = time / period + hash12(i, seed);
				float k = (float) Math.floor(tt);
				float f = tt - k;
				if (f > lifeFrac) continue;
				float progress = f / lifeFrac;
				float[] h = hash22(k * 7.13F + i, seed + 3.1F);
				float ang = h[0] * 2 * PI;
				float dx = (float) Math.cos(ang);
				float dy = (float) Math.sin(ang);
				float sx = dx * (0.08F + h[1] * 1.3F);
				float sy = dy * (0.08F + h[1] * 1.3F);
				float hx = sx + dx * len * progress * 1.4F;
				float hy = sy + dy * len * progress * 1.4F;
				float tl = len * Math.min(progress * 2.5F, 1) * 0.55F;
				float tx = hx - dx * tl;
				float ty = hy - dy * tl;
				float segx = hx - tx;
				float segy = hy - ty;
				float tseg = Math.clamp(((px - tx) * segx + (py - ty) * segy) / Math.max(segx * segx + segy * segy, 1e-6F), 0, 1);
				float dist = (float) Math.hypot(px - (tx + segx * tseg), py - (ty + segy * tseg));
				float width = 0.0022F / c;
				intensity += (float) Math.exp(-Math.pow(dist / width, 2)) * tseg * (1 - progress * 0.7F) * 2.2F;
			}
			if (intensity < 0.002F) return null;
			return new float[]{(color[0] * intensity + intensity * 0.25F) * strength,
					(color[1] * intensity + intensity * 0.25F) * strength, (color[2] * intensity + intensity * 0.25F) * strength, 0};
		}
		float radius = (float) Math.tan(size);
		float qx = px / radius;
		float qy = py / radius;
		float r = (float) Math.hypot(qx, qy);
		boolean hasRing = object.ring() >= 0;
		float reach = Math.max(1 + glow * 3, hasRing ? 2.3F : 1.05F);
		if (r > reach) return null;
		float[] col = new float[3];
		float alpha = 0;
		float rqx = qx * 0.94F + qy * 0.34F;
		float rqy = (qy * 0.94F - qx * 0.34F) / 0.3F;
		float rr = (float) Math.hypot(rqx, rqy);
		float ringBand = hasRing ? smoothstep(1.32F, 1.4F, rr) * (1 - smoothstep(2.05F, 2.15F, rr))
				* (0.65F + 0.35F * (float) Math.sin(rr * 40 + seed)) : 0;
		float[] ring = {red(object.ring()), green(object.ring()), blue(object.ring())};
		if (r < 1) {
			float nz = (float) Math.sqrt(1 - r * r);
			float ph = phase * 2 * PI;
			Vector3f light = new Vector3f((float) Math.sin(ph), 0.15F * (float) Math.sin(ph), (float) Math.cos(ph)).normalize();
			float lit = smoothstep(-0.06F, 0.18F, qx * light.x + qy * light.y + nz * light.z);
			float[] base = surface(qx, qy, color, second, pattern, seed, time);
			float limb = 0.72F + 0.28F * nz;
			for (int i = 0; i < 3; i++) col[i] = base[i] * limb * (0.06F + 0.94F * lit);
			alpha = 1 - smoothstep(0.965F, 1, r);
			if (ringBand > 0 && rqy < 0) {
				for (int i = 0; i < 3; i++) col[i] += (ring[i] * 0.9F - col[i]) * ringBand * 0.85F;
			}
		} else if (ringBand > 0) {
			for (int i = 0; i < 3; i++) col[i] = ring[i] * 0.9F * ringBand;
			alpha = ringBand * 0.85F;
		}
		float[] halo = new float[3];
		if (glow > 0) {
			float g = glow * (float) Math.exp(-Math.max(r - 0.92F, 0) * 3 / Math.max(glow, 0.15F)) * 0.6F;
			for (int i = 0; i < 3; i++) halo[i] = (color[i] + (second[i] - color[i]) * 0.4F) * g * (1 - alpha);
		}
		if (alpha < 0.002F && halo[0] + halo[1] + halo[2] < 0.003F) return null;
		return new float[]{(col[0] * alpha + halo[0]) * strength, (col[1] * alpha + halo[1]) * strength,
				(col[2] * alpha + halo[2]) * strength, alpha * strength};
	}

	private static float[] surface(float qx, float qy, float[] base, float[] second, int pattern, float seed, float time) {
		float[] out = new float[3];
		switch (pattern) {
			case 1 -> {
				float shade = 0;
				float gx = qx * 3.2F + seed;
				float gy = qy * 3.2F + seed;
				float cx = (float) Math.floor(gx);
				float cy = (float) Math.floor(gy);
				for (int y = -1; y <= 1; y++) {
					for (int x = -1; x <= 1; x++) {
						float[] h = hash22(cx + x, cy + y);
						float radius = 0.15F + 0.3F * h[0];
						float dist = (float) Math.hypot(gx - (cx + x) - h[0], gy - (cy + y) - h[1]);
						shade += smoothstep(radius, radius * 0.6F, dist) * 0.5F
								- smoothstep(radius * 1.15F, radius, dist) * smoothstep(radius * 0.8F, radius, dist) * 0.25F;
					}
				}
				float mix = Math.clamp(fbm(qx * 2.5F + seed, qy * 2.5F + seed) * 1.2F - 0.1F, 0, 1);
				float factor = 1 - Math.clamp(shade, -0.3F, 0.45F);
				for (int i = 0; i < 3; i++) out[i] = (base[i] + (second[i] - base[i]) * mix) * factor;
			}
			case 2 -> {
				float band = 0.5F + 0.5F * (float) Math.sin(qy * 13 + fbm(qx * 2 + seed, qy * 6 + seed) * 4);
				for (int i = 0; i < 3; i++) out[i] = base[i] + (second[i] - base[i]) * band;
			}
			case 3 -> {
				float spot = smoothstep(0.55F, 0.62F, fbm(qx * 3 + seed, qy * 3 + seed));
				for (int i = 0; i < 3; i++) out[i] = base[i] + (second[i] - base[i]) * spot;
			}
			case 4 -> {
				float wx = qx + 0.4F * fbm(qx * 2 + seed + time * 0.01F, qy * 2 + seed + time * 0.01F);
				float wy = qy + 0.4F * fbm(qx * 2 - seed, qy * 2 - seed);
				float swirl = smoothstep(0.35F, 0.7F, fbm(wx * 3, wy * 3));
				for (int i = 0; i < 3; i++) out[i] = base[i] + (second[i] - base[i]) * swirl;
			}
			default -> System.arraycopy(base, 0, out, 0, 3);
		}
		return out;
	}

	private static float fract(float x) {
		return x - (float) Math.floor(x);
	}

	private static float mod(float x, float y) {
		return x - y * (float) Math.floor(x / y);
	}

	static float hash12(float x, float y) {
		float p0 = fract(x * 0.1031F);
		float p1 = fract(y * 0.1031F);
		float p2 = fract(x * 0.1031F);
		float dot = p0 * (p1 + 33.33F) + p1 * (p2 + 33.33F) + p2 * (p0 + 33.33F);
		p0 += dot;
		p1 += dot;
		p2 += dot;
		return fract((p0 + p1) * p2);
	}

	static float[] hash22(float x, float y) {
		float p0 = fract(x * 0.1031F);
		float p1 = fract(y * 0.1030F);
		float p2 = fract(x * 0.0973F);
		float dot = p0 * (p1 + 33.33F) + p1 * (p2 + 33.33F) + p2 * (p0 + 33.33F);
		p0 += dot;
		p1 += dot;
		p2 += dot;
		return new float[]{fract((p0 + p1) * p2), fract((p0 + p2) * p1)};
	}

	static float noise(float x, float y) {
		float ix = (float) Math.floor(x);
		float iy = (float) Math.floor(y);
		float fx = x - ix;
		float fy = y - iy;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		float a = hash12(ix, iy);
		float b = hash12(ix + 1, iy);
		float c = hash12(ix, iy + 1);
		float d = hash12(ix + 1, iy + 1);
		return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
	}

	static float fbm(float x, float y) {
		float sum = 0;
		float amplitude = 0.5F;
		for (int i = 0; i < 4; i++) {
			sum += noise(x, y) * amplitude;
			x = x * 2.03F + 1.7F;
			y = y * 2.03F + 9.2F;
			amplitude *= 0.5F;
		}
		return sum;
	}

	static float smoothstep(float edge0, float edge1, float x) {
		float t = Math.clamp((x - edge0) / (edge1 - edge0), 0F, 1F);
		return t * t * (3 - 2 * t);
	}
}
