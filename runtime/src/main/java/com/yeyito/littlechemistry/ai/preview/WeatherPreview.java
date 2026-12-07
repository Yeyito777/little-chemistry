package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.weather.DynamicPrecipitation;
import com.yeyito.littlechemistry.weather.DynamicSkyObject;
import com.yeyito.littlechemistry.weather.DynamicSkyTint;
import com.yeyito.littlechemistry.weather.DynamicWeatherEvent;
import com.yeyito.littlechemistry.weather.DynamicWeatherSpec;
import com.yeyito.littlechemistry.weather.SkyGeometry;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Invented weather as players see it: for each event, a full 360-degree panorama of the sky by day and by night with
 * the event at full strength (sky and fog colours, fog distance on the ground, clouds, stars, sun and moon tints, every
 * sky object drawn by a CPU copy of the in-game sky shader, and the precipitation streaks), next to the vanilla sky for
 * comparison; and the content's permanent sky objects the same way.
 */
public final class WeatherPreview {
	private static final int WIDTH = 720;
	private static final int HEIGHT = 230;
	private static final float TOP = 90;
	private static final float BOTTOM = -25;
	private static final float SECONDS = 37.5F;
	/** Mid-morning and late evening, so the sun and moon sit well clear of the stretched zenith row. */
	private static final float DAY = -0.55F;
	private static final float NIGHT = (float) Math.PI - 0.6F;

	private WeatherPreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		DynamicWeatherSpec spec = content.weather();
		if (spec == null) return sheets;
		for (DynamicWeatherEvent event : spec.events()) {
			List<PreviewImage> cells = new ArrayList<>();
			cells.add(panorama(event.displayName() + ": day", event, event.skyObjects(), DAY, 1));
			cells.add(panorama(event.displayName() + ": night", event, event.skyObjects(), NIGHT, 1));
			cells.add(panorama("vanilla sky, same time (" + (event.time() == DynamicWeatherEvent.Time.DAY ? "day" : "night") + ")",
					null, List.of(), event.time() == DynamicWeatherEvent.Time.DAY ? DAY : NIGHT, 1));
			String file = "weather-" + event.id() + ".png";
			PreviewImage.grid(cells, 1).writePng(directory.resolve(file));
			sheets.add(new ContentPreview.Sheet(file, "360-degree sky panoramas (N E S W across, horizon at the dashed "
					+ "line) at full strength by day and by night, then the vanilla sky; precipitation streaks drawn as "
					+ "seen within a few blocks. " + summary(event)));
		}
		if (!spec.sky().isEmpty()) {
			List<PreviewImage> cells = new ArrayList<>();
			cells.add(panorama("permanent sky: day", null, spec.sky(), DAY, 1));
			cells.add(panorama("permanent sky: night", null, spec.sky(), NIGHT, 1));
			PreviewImage.grid(cells, 1).writePng(directory.resolve("weather-sky.png"));
			sheets.add(new ContentPreview.Sheet("weather-sky.png", "the permanent sky objects (always shown in "
					+ String.join(", ", spec.skyDimensions()) + ") in 360-degree panoramas by day and night"));
		}
		return sheets;
	}

	static String summary(DynamicWeatherEvent event) {
		StringBuilder text = new StringBuilder();
		text.append(String.format(Locale.ROOT, "Lasts %d-%d s, fades %.0f s", event.minSeconds(), event.maxSeconds(),
				event.fadeSeconds()));
		if (event.chancePerDay() > 0) {
			text.append(String.format(Locale.ROOT, "; natural %.1f%% per day (about every %.0f days)%s",
					event.chancePerDay() * 100, 1 / event.chancePerDay(),
					event.time() == DynamicWeatherEvent.Time.ANY ? "" : " at " + event.time().name().toLowerCase(Locale.ROOT)));
		} else {
			text.append("; never natural (commands/behavior start it)");
		}
		text.append("; in ").append(String.join(", ", event.where().dimensions()));
		if (!event.where().biomes().isEmpty()) text.append(" biomes ").append(String.join(", ", event.where().biomes()));
		if (event.precipitation() != null) {
			DynamicPrecipitation p = event.precipitation();
			text.append(String.format(Locale.ROOT, "; %s #%06X density %.2f speed %.1f wind %.1f", p.style().name().toLowerCase(Locale.ROOT),
					p.color(), p.density(), p.speed(), p.wind()));
			if (p.particle() != null) text.append(", ").append(p.particlesPerTick()).append(" ").append(p.particle()).append("/tick");
		}
		return text.append('.').toString();
	}

	static PreviewImage panorama(String title, DynamicWeatherEvent event, List<DynamicSkyObject> objects, float sunAngle,
			float weight) {
		PreviewImage image = new PreviewImage(WIDTH, HEIGHT, 0xFF000000);
		DynamicSkyTint sky = event == null ? null : event.sky();
		float day = SkyGeometry.daylight(sunAngle);
		float moonAngle = sunAngle + (float) Math.PI;
		float starAngle = sunAngle;
		float[] zenith = mix(new float[]{0.02F, 0.02F, 0.06F}, new float[]{0.47F, 0.65F, 1.0F}, day);
		float[] horizon = mix(new float[]{0.04F, 0.05F, 0.10F}, new float[]{0.75F, 0.85F, 1.0F}, day);
		if (sky != null) {
			zenith = mix(zenith, rgb(sky.skyColor()), weight * sky.skyStrength());
			horizon = mix(mix(horizon, rgb(sky.skyColor()), weight * sky.skyStrength() * 0.6F), rgb(sky.fogColor()),
					weight * sky.fogStrength());
		}
		float light = sky == null ? 1 : 1 + (sky.light() - 1) * weight;
		float[] lightTint = sky == null ? new float[]{1, 1, 1} : mix(new float[]{1, 1, 1}, rgb(sky.lightColor()), weight * sky.lightStrength());
		float fogDistance = sky == null || sky.fogDistance() <= 0 ? 192 : sky.fogDistance();
		float stars = Math.max(0, 0.5F * (1 - day));
		if (sky != null && sky.stars() >= 0) stars += (sky.stars() - stars) * weight;
		float[] starTint = sky == null ? new float[]{1, 1, 1} : mix(new float[]{1, 1, 1}, rgb(sky.starColor()), weight);
		float[] moonTint = sky == null ? new float[]{1, 1, 1} : mix(new float[]{1, 1, 1}, rgb(sky.moonColor()), weight);
		float moonAlpha = sky == null ? 1 : 1 + (sky.moonAlpha() - 1) * weight;
		float moonScale = sky == null ? 1 : 1 + (sky.moonScale() - 1) * weight;
		float[] sunTint = sky == null ? new float[]{1, 1, 1} : mix(new float[]{1, 1, 1}, rgb(sky.sunColor()), weight);
		float sunAlpha = sky == null ? 1 : 1 + (sky.sunAlpha() - 1) * weight;
		Vector3f sun = celestial(sunAngle);
		Vector3f moon = celestial(moonAngle);
		Random random = new Random(1234);
		int horizonRow = row(0);
		List<Vector3f> directions = new ArrayList<>();
		for (DynamicSkyObject object : objects) {
			directions.add(SkyGeometry.direction(object, sunAngle, moonAngle, starAngle, 18_000));
		}
		for (int y = 0; y < HEIGHT; y++) {
			float elevation = TOP - (TOP - BOTTOM) * y / (HEIGHT - 1F);
			for (int x = 0; x < WIDTH; x++) {
				float azimuth = 360F * x / WIDTH;
				Vector3f d = direction(elevation, azimuth);
				float[] color;
				if (elevation >= 0) {
					float t = (float) Math.pow(1 - elevation / 90F, 3);
					color = mix(zenith, horizon, t);
					if (stars > 0.01F && hashStar(x, y) > 0.9965F) color = add(color, scale(starTint, stars * 1.4F));
					color = add(color, scale(sunTint, sunAlpha * disc(d, sun, 4.0F) * 1.2F));
					color = mix(color, scale(moonTint, 0.95F), moonAlpha * disc(d, moon, 2.6F * moonScale) * (1 - day * 0.6F));
					float cloud = clouds(d, sky, weight);
					if (cloud > 0) color = mix(color, cloudColor(sky, weight, day), cloud);
				} else {
					float distance = Math.min(400, 1.6F / Math.max(0.004F, (float) Math.sin(Math.toRadians(-elevation))) * 2);
					float[] grass = {0.32F * light * lightTint[0], 0.55F * light * lightTint[1], 0.22F * light * lightTint[2]};
					grass = scale(grass, 0.25F + 0.75F * day);
					float fog = Math.clamp(distance / fogDistance, 0, 1);
					color = mix(grass, horizon, fog * fog);
				}
				for (int i = 0; i < objects.size(); i++) {
					DynamicSkyObject object = objects.get(i);
					float strength = weight * object.brightness() * SkyGeometry.visibility(object.visibility(), day);
					if (strength <= 0.003F || elevation < 0) continue;
					if (object.kind() == DynamicSkyObject.Kind.METEORS) {
						meteors(color, object, directions.get(i), elevation, azimuth, strength);
						continue;
					}
					float[] shaded = SkyGeometry.shade(object, directions.get(i), d, SECONDS, strength);
					if (shaded == null) continue;
					for (int c = 0; c < 3; c++) color[c] = color[c] * (1 - shaded[3]) + shaded[c];
				}
				image.set(x, y, pack(color));
			}
		}
		if (event != null && event.precipitation() != null) precipitation(image, event.precipitation(), weight, random);
		for (int x = 0; x < WIDTH; x += 6) image.fill(x, horizonRow, 3, 1, 0xFF404040);
		String[] marks = {"N", "E", "S", "W"};
		for (int i = 0; i < 4; i++) image.label(marks[i], WIDTH * i / 4 + 4, horizonRow + 4);
		image.label(title.toUpperCase(Locale.ROOT), 6, 6);
		return image;
	}

	/**
	 * Meteor streaks are thinner than a preview pixel and last a moment: overlay several moments and keep the brightest
	 * of 4x4 sub-pixel samples, so a still shows a typical few seconds of the shower.
	 */
	private static void meteors(float[] color, DynamicSkyObject object, Vector3f radiant, float elevation, float azimuth,
			float strength) {
		float pixel = (TOP - BOTTOM) / (HEIGHT - 1F);
		float[] best = null;
		for (int m = 0; m < 6; m++) {
			for (int sy = 0; sy < 4; sy++) {
				for (int sx = 0; sx < 4; sx++) {
					Vector3f d = direction(elevation + (sy - 1.5F) * pixel / 4, azimuth + (sx - 1.5F) * pixel / 4);
					float[] shaded = SkyGeometry.shade(object, radiant, d, SECONDS + m * 2.9F, strength);
					if (shaded != null && (best == null || shaded[0] + shaded[1] + shaded[2] > best[0] + best[1] + best[2])) {
						best = shaded;
					}
				}
			}
			if (best != null) for (int c = 0; c < 3; c++) color[c] += best[c];
			best = null;
		}
	}

	private static void precipitation(PreviewImage image, DynamicPrecipitation p, float weight, Random random) {
		int streaks = (int) (380 * p.density());
		int rgb = p.color();
		float alpha = p.opacity() * weight * 0.85F;
		boolean snow = p.style() == DynamicPrecipitation.Style.SNOW;
		if (p.style() != DynamicPrecipitation.Style.NONE) {
			for (int i = 0; i < streaks; i++) {
				int x = random.nextInt(WIDTH);
				int y = random.nextInt(HEIGHT);
				int length = snow ? 2 : (int) (10 + 12 * Math.min(2, p.speed()));
				int width = Math.max(1, Math.round(p.width() * (snow ? 2 : 1)));
				for (int s = 0; s < length; s++) {
					int px = x + Math.round(p.wind() * s);
					for (int w = 0; w < width; w++) blend(image, px + w, y + s, rgb, alpha * (snow ? 1 : 0.7F));
				}
			}
		}
		if (p.particlesPerTick() > 0) {
			int count = Math.min(400, p.particlesPerTick() * 12);
			int particleColor = p.particle() != null && p.particle().startsWith("custom:") ? rgb : 0xD8D8D8;
			for (int i = 0; i < count; i++) {
				int x = random.nextInt(WIDTH);
				int y = random.nextInt(HEIGHT);
				for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) blend(image, x + a, y + b, particleColor, weight * 0.9F);
			}
		}
	}

	private static float clouds(Vector3f d, DynamicSkyTint sky, float weight) {
		if (d.y <= 0.02F) return 0;
		float u = d.x / d.y * 0.6F;
		float v = d.z / d.y * 0.6F;
		float n = (float) (Math.sin(u * 3.1) * Math.cos(v * 2.7) + Math.sin(u * 7.3 + v * 5.1) * 0.5);
		float cover = Math.clamp((n - 0.35F) * 2.5F, 0, 1) * Math.clamp((1 - d.y) * 1.6F, 0, 1);
		float opacity = sky == null ? 1 : 1 + (sky.cloudOpacity() - 1) * weight;
		return cover * 0.8F * opacity;
	}

	private static float[] cloudColor(DynamicSkyTint sky, float weight, float day) {
		float[] white = scale(new float[]{1, 1, 1}, 0.2F + 0.8F * day);
		return sky == null ? white : mix(white, rgb(sky.cloudColor()), weight * sky.cloudStrength());
	}

	private static Vector3f celestial(float angle) {
		return new org.joml.Matrix4f().rotationY((float) (-Math.PI / 2)).rotateX(angle).transformDirection(new Vector3f(0, 1, 0));
	}

	private static float disc(Vector3f d, Vector3f center, float degrees) {
		float angle = (float) Math.toDegrees(Math.acos(Math.clamp(d.dot(center), -1, 1)));
		return angle < degrees ? 1 : angle < degrees * 1.15F ? 1 - (angle - degrees) / (degrees * 0.15F) : 0;
	}

	private static Vector3f direction(float elevation, float azimuth) {
		double el = Math.toRadians(elevation);
		double az = Math.toRadians(azimuth);
		return new Vector3f((float) (Math.sin(az) * Math.cos(el)), (float) Math.sin(el), (float) (-Math.cos(az) * Math.cos(el)));
	}

	private static int row(float elevation) {
		return Math.round((TOP - elevation) / (TOP - BOTTOM) * (HEIGHT - 1));
	}

	private static float hashStar(int x, int y) {
		long h = x * 73856093L ^ y * 19349663L;
		h ^= h >>> 13;
		h *= 0x5DEECE66DL;
		return ((h >>> 16) & 0xFFFF) / 65536F;
	}

	private static void blend(PreviewImage image, int x, int y, int rgb, float alpha) {
		if (x < 0 || y < 0 || x >= image.width() || y >= image.height()) return;
		int a = Math.clamp(Math.round(alpha * 255), 0, 255);
		image.set(x, y, PreviewImage.blend(image.get(x, y), rgb, a));
	}

	private static float[] rgb(int color) {
		return new float[]{((color >> 16) & 255) / 255F, ((color >> 8) & 255) / 255F, (color & 255) / 255F};
	}

	private static float[] mix(float[] a, float[] b, float t) {
		t = Math.clamp(t, 0, 1);
		return new float[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
	}

	private static float[] add(float[] a, float[] b) {
		return new float[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	private static float[] scale(float[] a, float s) {
		return new float[]{a[0] * s, a[1] * s, a[2] * s};
	}

	private static int pack(float[] color) {
		int r = Math.clamp(Math.round(color[0] * 255), 0, 255);
		int g = Math.clamp(Math.round(color[1] * 255), 0, 255);
		int b = Math.clamp(Math.round(color[2] * 255), 0, 255);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}
}
