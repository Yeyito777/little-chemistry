package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.screenfx.DynamicFxOverlay;
import com.yeyito.littlechemistry.screenfx.DynamicFxSpec;
import com.yeyito.littlechemistry.screenfx.DynamicLightField;
import com.yeyito.littlechemistry.screenfx.DynamicLightSpec;
import com.yeyito.littlechemistry.screenfx.DynamicScreenEffect;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Headless pictures of screen effects and carried light for the model to check. Effects are applied, with the same
 * mixing maths as the client, to a synthetic first-person view (sky, grass, a stone and a log pillar, far hills, a
 * hotbar and crosshair) at moments through each effect's envelope; light is shown as the lit floor and wall of a dark
 * cave around the carrier, beside a torch for scale.
 */
public final class ScreenFxPreview {
	static final int VIEW_W = 256;
	static final int VIEW_H = 144;
	private static final int CELL_W = VIEW_W + 8;
	private static final int CELL_H = VIEW_H + 24;
	private static final float VANILLA_FOG_END = 160;
	private static final float BASE_FOV = 70;
	/** Screen pixels per game GUI pixel at a typical window, so blur radii look like the game's. */
	private static final float BLUR_SCALE = VIEW_W / 640.0F;

	private ScreenFxPreview() {
	}

	/** Writes {@code screen-fx.png} and/or {@code light.png} for the spec and describes them. */
	public static List<ContentPreview.Sheet> write(DynamicFxSpec fx, java.nio.file.Path directory)
			throws java.io.IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (!fx.effects().isEmpty()) {
			effects(fx).writePng(directory.resolve("screen-fx.png"));
			sheets.add(new ContentPreview.Sheet("screen-fx.png", "one row per screen effect on a sample first-person "
					+ "view (sky, grass, a stone pillar 6 blocks away, a log 12 away, hills, crosshair and hotbar): four "
					+ "moments through its envelope (played: rising, early hold, late hold, falling; state: fading in, "
					+ "on, on/pulse dip, fading out) at full intensity, then its envelope curve and layers. Shake shows "
					+ "as one displaced sample; blur is at a typical window size"));
		}
		if (fx.light() != null) {
			light(fx.light()).writePng(directory.resolve("light.png"));
			sheets.add(new ContentPreview.Sheet("light.png", "the light cast by the carrier (yellow square, eye "
					+ "height) in a pitch-dark cave: the floor from above and a wall 3 blocks away, each square one "
					+ "block, beside a torch-level white light for scale" + (fx.light().stateDriven()
							? "; first at its state values 1, 0.3 and 0 (the state behavior sets on the stack/entity)"
							: "")));
		}
		return sheets;
	}

	/** One row per effect: frames through its envelope and a curve cell. */
	public static PreviewImage effects(DynamicFxSpec fx) {
		List<PreviewImage> cells = new ArrayList<>();
		int columns = 5;
		for (DynamicScreenEffect effect : fx.effects()) {
			List<float[]> moments = moments(effect);
			for (float[] moment : moments) {
				ScreenFxMixer.Frame frame = ScreenFxMixer.mix(List.of(new ScreenFxMixer.Layer("preview", effect,
						moment[1], 7)), moment[0], 1, 1);
				PreviewImage view = view(frame, fx, moment[0]);
				PreviewImage cell = new PreviewImage(CELL_W, CELL_H, 0xFF202020);
				cell.blit(view, 4, 20);
				cell.label(effect.id() + " " + label(effect, moment), 4, 4);
				cells.add(cell);
			}
			cells.add(curve(effect));
		}
		return PreviewImage.grid(cells, columns);
	}

	private static String label(DynamicScreenEffect effect, float[] moment) {
		if (effect.trigger().sustained()) {
			return moment[2] == 0 ? "fading in" : moment[2] == 1 ? "on" : moment[2] == 2 ? "fading out" : "pulse dip";
		}
		return String.format(Locale.ROOT, "t %.2fs", moment[0]);
	}

	/** {time, weight, phase} samples: four moments of a played effect, or in/on/out/strongest for a sustained one. */
	static List<float[]> moments(DynamicScreenEffect effect) {
		List<float[]> moments = new ArrayList<>();
		if (effect.trigger().sustained()) {
			float on = peakTime(effect, 0.4F);
			moments.add(new float[] {0.1F, 0.5F, 0});
			moments.add(new float[] {on, 1, 1});
			moments.add(new float[] {effect.pulseHz() > 0 ? on + 0.5F / effect.pulseHz() : on + 0.5F, 1,
					effect.pulseHz() > 0 ? 3 : 1});
			moments.add(new float[] {on + 1, 0.4F, 2});
			return moments;
		}
		float attack = effect.attack(), hold = effect.hold(), release = effect.release();
		float[] times = {attack * 0.5F, attack + hold * 0.15F, attack + hold * 0.75F, attack + hold + release * 0.5F};
		if (hold <= 0) times[1] = attack;
		if (hold <= 0) times[2] = attack + release * 0.2F;
		for (float time : times) moments.add(new float[] {time, Math.max(0, ScreenFxMixer.played(effect, time)), -1});
		return moments;
	}

	private static float peakTime(DynamicScreenEffect effect, float fallback) {
		if (effect.pulseHz() <= 0) return fallback;
		return (float) (Math.round(fallback * effect.pulseHz() - 0.5) + 0.5) / effect.pulseHz();
	}

	/** The envelope (times the pulse) over the effect's run, with its layers listed. */
	static PreviewImage curve(DynamicScreenEffect effect) {
		PreviewImage cell = new PreviewImage(CELL_W, CELL_H, 0xFF202020);
		int left = 8, top = 40, width = CELL_W - 16, height = 70;
		cell.fill(left, top, width, height, 0xFF2E3238);
		float span = effect.trigger().sustained() ? effect.attack() + 2 + effect.release()
				: Math.max(0.05F, effect.duration());
		int previous = -1;
		for (int x = 0; x < width; x++) {
			float t = span * x / (width - 1);
			float level;
			if (effect.trigger().sustained()) {
				float onEnd = effect.attack() + 2;
				level = t < effect.attack() ? ScreenFxMixer.smooth(t / Math.max(0.001F, effect.attack()))
						: t < onEnd ? 1 : ScreenFxMixer.smooth(1 - (t - onEnd) / Math.max(0.001F, effect.release()));
			} else {
				level = Math.max(0, ScreenFxMixer.played(effect, t));
			}
			level *= ScreenFxMixer.pulse(effect, t);
			int y = top + height - 1 - Math.round(level * (height - 1));
			if (previous >= 0) {
				for (int row = Math.min(previous, y); row <= Math.max(previous, y); row++) {
					cell.fill(left + x, row, 1, 1, 0xFFFFD24A);
				}
			}
			previous = y;
		}
		cell.label(effect.id() + " " + (effect.trigger().sustained() ? "while " + effect.trigger().serialized()
				: "played"), 4, 4);
		cell.label(String.format(Locale.ROOT, "0 TO %.1fS", span), left, top + height + 4);
		cell.label(layers(effect), 4, 20);
		return cell;
	}

	private static String layers(DynamicScreenEffect effect) {
		List<String> names = new ArrayList<>();
		if (effect.shake() > 0) names.add("shake");
		if (effect.fov() != 1) names.add("fov");
		if (effect.roll() != 0) names.add("roll");
		if ((effect.tint() >>> 24) != 0) names.add("tint");
		if (effect.vignette() > 0) names.add("vignette");
		if (effect.overlay() != null) names.add("overlay");
		if (effect.blur() > 0) names.add("blur");
		if (effect.distortion() > 0) names.add("wobble");
		if (effect.saturation() != 1 || effect.contrast() != 1 || effect.brightness() != 0) names.add("grade");
		if (effect.aberration() > 0) names.add("aberr");
		if (effect.hasFog()) names.add("fog");
		String text = String.join(" ", names);
		return text.length() > 30 ? text.substring(0, 30) : text;
	}

	/** The sample view with one frame of effects applied, as the client would draw it. */
	static PreviewImage view(ScreenFxMixer.Frame frame, DynamicFxSpec fx, double time) {
		float[] rgb = new float[VIEW_W * VIEW_H * 3];
		float fov = BASE_FOV * frame.fovScale();
		double zoom = Math.tan(Math.toRadians(BASE_FOV / 2)) / Math.tan(Math.toRadians(fov / 2));
		double roll = Math.toRadians(frame.roll());
		double cos = Math.cos(roll), sin = Math.sin(roll);
		double pixelsPerDegree = VIEW_H / BASE_FOV;
		double shiftX = frame.shakeYaw() * pixelsPerDegree, shiftY = -frame.shakePitch() * pixelsPerDegree;
		for (int y = 0; y < VIEW_H; y++) {
			for (int x = 0; x < VIEW_W; x++) {
				double dx = x + 0.5 - VIEW_W / 2.0, dy = y + 0.5 - VIEW_H / 2.0;
				double rx = dx * cos + dy * sin, ry = -dx * sin + dy * cos;
				double sx = rx / zoom + shiftX, sy = ry / zoom + shiftY;
				float[] sample = scene(sx, sy);
				float depth = sample[3];
				for (ScreenFxMixer.Fog fog : frame.fogs()) {
					float end = ScreenFxMixer.fogEnd(VANILLA_FOG_END, fog);
					float start = ScreenFxMixer.fogStart(VANILLA_FOG_END * 0.9F, end, fog);
					float amount = depth >= 1e6F ? fog.weight() : ScreenFxMixer.smooth((depth - start) / Math.max(0.5F, end - start));
					amount = Math.min(amount, 1);
					sample[0] += (((fog.rgb() >> 16) & 255) / 255F - sample[0]) * amount;
					sample[1] += (((fog.rgb() >> 8) & 255) / 255F - sample[1]) * amount;
					sample[2] += ((fog.rgb() & 255) / 255F - sample[2]) * amount;
				}
				int index = (y * VIEW_W + x) * 3;
				rgb[index] = sample[0];
				rgb[index + 1] = sample[1];
				rgb[index + 2] = sample[2];
			}
		}
		if (frame.needsPost()) rgb = post(rgb, frame, time);
		PreviewImage image = new PreviewImage(VIEW_W, VIEW_H, 0xFF000000);
		for (int y = 0; y < VIEW_H; y++) {
			for (int x = 0; x < VIEW_W; x++) {
				int index = (y * VIEW_W + x) * 3;
				image.set(x, y, pack(rgb[index], rgb[index + 1], rgb[index + 2]));
			}
		}
		for (ScreenFxMixer.Overlay overlay : frame.overlays()) {
			DynamicFxOverlay picture = fx.overlay(overlay.overlay());
			if (picture != null) stretch(image, picture.texture(), overlay.alpha());
		}
		for (ScreenFxMixer.Vignette vignette : frame.vignettes()) vignette(image, vignette);
		for (int tint : frame.tints()) {
			int alpha = tint >>> 24;
			for (int y = 0; y < VIEW_H; y++) for (int x = 0; x < VIEW_W; x++) {
				image.set(x, y, PreviewImage.blend(image.get(x, y), tint, alpha));
			}
		}
		hud(image);
		return image;
	}

	/** RGB 0..1 plus depth (blocks; huge for sky) of the synthetic world at a screen offset from the centre. */
	static float[] scene(double sx, double sy) {
		double horizon = -VIEW_H * 0.05;
		double focal = VIEW_H / 2.0 / Math.tan(Math.toRadians(BASE_FOV / 2));
		// Pillars: stone at 6 blocks left of centre, a log at 12 blocks right.
		float[] pillar = pillar(sx, sy, horizon, focal, -2.2, 6, 1.0, 3.2, 0.48F, 0.48F, 0.5F, true);
		if (pillar != null) return pillar;
		pillar = pillar(sx, sy, horizon, focal, 3.5, 12, 0.9, 4.5, 0.42F, 0.3F, 0.17F, false);
		if (pillar != null) return pillar;
		if (sy < horizon) {
			double up = Math.min(1, (horizon - sy) / (VIEW_H * 0.6));
			// Far hills on the horizon.
			double hill = 10 + 7 * Math.sin(sx * 0.045) + 4 * Math.sin(sx * 0.11 + 1.3);
			if (horizon - sy < hill) return new float[] {0.36F, 0.5F, 0.38F, 120};
			return new float[] {(float) (0.62 - 0.25 * up), (float) (0.76 - 0.2 * up), 1.0F, 1e7F};
		}
		double depth = focal * 1.62 / Math.max(0.5, sy - horizon);
		double worldX = sx * depth / focal;
		boolean checker = ((int) Math.floor(worldX) + (int) Math.floor(depth)) % 2 == 0;
		float shade = checker ? 1.0F : 0.88F;
		return new float[] {0.36F * shade, 0.62F * shade, 0.24F * shade, (float) depth};
	}

	private static float[] pillar(double sx, double sy, double horizon, double focal, double worldX, double depth,
			double width, double height, float r, float g, float b, boolean stone) {
		double left = (worldX - width / 2) * focal / depth, right = (worldX + width / 2) * focal / depth;
		double bottom = horizon + focal * 1.62 / depth, top = bottom - height * focal / depth;
		if (sx < left || sx > right || sy < top || sy > bottom) return null;
		double u = (sx - left) / (right - left), v = (sy - top) / (bottom - top);
		float shade = stone ? (((int) (u * 4) + (int) (v * 12)) % 2 == 0 ? 1.0F : 0.9F)
				: (float) (0.85 + 0.15 * Math.sin(u * 18));
		return new float[] {r * shade, g * shade, b * shade, (float) depth};
	}

	private static float[] post(float[] rgb, ScreenFxMixer.Frame frame, double time) {
		float[] source = rgb;
		int radius = Math.round(frame.blur() * BLUR_SCALE * 2);
		if (radius >= 1) source = boxBlur(boxBlur(source, radius, true), radius, false);
		float[] out = new float[source.length];
		float t = (float) (time % 1000.0) * frame.distortionSpeed();
		for (int y = 0; y < VIEW_H; y++) {
			for (int x = 0; x < VIEW_W; x++) {
				double u = (x + 0.5) / VIEW_W, v = 1 - (y + 0.5) / VIEW_H;
				if (frame.distortion() > 0) {
					double ox = Math.sin(v * 23 + t * 5.3) + 0.5 * Math.sin(v * 57 - t * 7.1);
					double oy = Math.cos(u * 19 + t * 4.7) + 0.5 * Math.cos(u * 43 + t * 6.3);
					u = clamp01(u + ox * frame.distortion() * 0.008);
					v = clamp01(v + oy * frame.distortion() * 0.008);
				}
				float r, g, b;
				if (frame.aberration() > 0) {
					double shiftU = (u - 0.5) * frame.aberration() * 0.02, shiftV = (v - 0.5) * frame.aberration() * 0.02;
					r = sample(source, u + shiftU, v + shiftV, 0);
					g = sample(source, u, v, 1);
					b = sample(source, u - shiftU, v - shiftV, 2);
				} else {
					r = sample(source, u, v, 0);
					g = sample(source, u, v, 1);
					b = sample(source, u, v, 2);
				}
				float luma = 0.299F * r + 0.587F * g + 0.114F * b;
				r = luma + (r - luma) * frame.saturation();
				g = luma + (g - luma) * frame.saturation();
				b = luma + (b - luma) * frame.saturation();
				int index = (y * VIEW_W + x) * 3;
				out[index] = (r - 0.5F) * frame.contrast() + 0.5F + frame.brightness();
				out[index + 1] = (g - 0.5F) * frame.contrast() + 0.5F + frame.brightness();
				out[index + 2] = (b - 0.5F) * frame.contrast() + 0.5F + frame.brightness();
			}
		}
		return out;
	}

	private static float sample(float[] rgb, double u, double v, int channel) {
		int x = (int) Math.max(0, Math.min(VIEW_W - 1, Math.floor(clamp01(u) * VIEW_W)));
		int y = (int) Math.max(0, Math.min(VIEW_H - 1, Math.floor((1 - clamp01(v)) * VIEW_H)));
		return rgb[(y * VIEW_W + x) * 3 + channel];
	}

	private static float[] boxBlur(float[] rgb, int radius, boolean horizontal) {
		float[] out = new float[rgb.length];
		for (int y = 0; y < VIEW_H; y++) {
			for (int x = 0; x < VIEW_W; x++) {
				float r = 0, g = 0, b = 0;
				int count = 0;
				for (int k = -radius; k <= radius; k++) {
					int px = horizontal ? Math.max(0, Math.min(VIEW_W - 1, x + k)) : x;
					int py = horizontal ? y : Math.max(0, Math.min(VIEW_H - 1, y + k));
					int index = (py * VIEW_W + px) * 3;
					r += rgb[index];
					g += rgb[index + 1];
					b += rgb[index + 2];
					count++;
				}
				int index = (y * VIEW_W + x) * 3;
				out[index] = r / count;
				out[index + 1] = g / count;
				out[index + 2] = b / count;
			}
		}
		return out;
	}

	private static void stretch(PreviewImage image, DynamicTextureSpec texture, float alpha) {
		int[] argb = texture.argb();
		int width = texture.width(), height = texture.height();
		for (int y = 0; y < VIEW_H; y++) {
			for (int x = 0; x < VIEW_W; x++) {
				int pixel = argb[Math.min(height - 1, y * height / VIEW_H) * width + Math.min(width - 1, x * width / VIEW_W)];
				int a = Math.round((pixel >>> 24) * Math.max(0, Math.min(1, alpha)));
				if (a > 0) image.set(x, y, PreviewImage.blend(image.get(x, y), pixel, a));
			}
		}
	}

	private static void vignette(PreviewImage image, ScreenFxMixer.Vignette vignette) {
		float strength = Math.max(0, Math.min(1, vignette.strength()));
		for (int y = 0; y < VIEW_H; y++) {
			for (int x = 0; x < VIEW_W; x++) {
				float dx = (x + 0.5F - VIEW_W / 2F) / (VIEW_W / 2F), dy = (y + 0.5F - VIEW_H / 2F) / (VIEW_H / 2F);
				float radius = (float) Math.sqrt(dx * dx + dy * dy) / (float) Math.sqrt(2);
				int a = Math.round(ScreenFxMixer.smooth((radius - 0.35F) / 0.65F) * strength * 255);
				if (a > 0) image.set(x, y, PreviewImage.blend(image.get(x, y), vignette.rgb(), a));
			}
		}
	}

	private static void hud(PreviewImage image) {
		int cx = VIEW_W / 2, cy = VIEW_H / 2;
		image.fill(cx - 4, cy, 9, 1, 0xFFFFFFFF);
		image.fill(cx, cy - 4, 1, 9, 0xFFFFFFFF);
		int barW = 92, barH = 11, barX = (VIEW_W - barW) / 2, barY = VIEW_H - barH - 2;
		image.fill(barX, barY, barW, barH, 0xFF3A3A3A);
		for (int slot = 0; slot < 9; slot++) image.fill(barX + 1 + slot * 10, barY + 1, 9, 9, 0xFF8B8B8B);
		image.fill(barX + 1, barY + 1, 9, 9, 0xFFE0E0E0);
	}

	/** The carrier's light on a dark cave floor (top-down) and wall, beside a torch for scale. */
	public static PreviewImage light(DynamicLightSpec light) {
		List<PreviewImage> cells = new ArrayList<>();
		if (light.stateDriven()) {
			// The light as its state sets it: full, a faint 0.3 (banked, idling), and 0 (dark).
			for (double value : new double[] {1, 0.3}) {
				int level = light.levelAt(value), color = light.colorAt(value);
				cells.add(lightCell("state." + light.state() + "=" + (value == 1 ? "1" : "0.3") + ": " + level + " "
						+ String.format(Locale.ROOT, "%06X", color), level, color, when(light)));
			}
			cells.add(lightCell("state." + light.state() + "=0: dark", 0, DynamicLightSpec.WHITE, when(light)));
		} else {
			cells.add(lightCell("this light " + light.level() + " " + String.format(Locale.ROOT, "%06X", light.color()),
					light.level(), light.color(), when(light)));
		}
		cells.add(lightCell("torch 14 for scale", 14, DynamicLightSpec.WHITE, "held"));
		return PreviewImage.grid(cells, cells.size());
	}

	private static String when(DynamicLightSpec light) {
		List<String> names = new ArrayList<>();
		for (DynamicLightSpec.When when : DynamicLightSpec.When.values()) {
			if (light.shines(when)) names.add(when.serializedName());
		}
		return String.join(" ", names);
	}

	private static PreviewImage lightCell(String title, int level, int color, String when) {
		int blocks = 33, scale = 8;
		PreviewImage cell = new PreviewImage(blocks * scale + 8, blocks * scale + 16 * scale + 72, 0xFF202020);
		DynamicLightField field = new DynamicLightField(new double[] {16.5}, new double[] {1.6}, new double[] {16.5},
				new int[] {level}, new int[] {color}, level > 0 ? 1 : 0);
		// Floor (y = 0 blocks) seen from above; the carrier stands at the centre.
		int top = 36;
		for (int z = 0; z < blocks; z++) {
			for (int x = 0; x < blocks; x++) {
				int lit = field.level(x, 0, z);
				int base = ((x + z) & 1) == 0 ? 0xFF7A7A7A : 0xFF707070;
				cell.fill(4 + x * scale, top + z * scale, scale, scale, lit(base, lit, field.tint(x, 0, z)));
			}
		}
		cell.fill(4 + 16 * scale + 2, top + 16 * scale + 2, scale - 4, scale - 4, 0xFFFFE070);
		// Wall: the face 3 blocks north of the carrier, 16 blocks tall from the floor.
		int wallTop = top + blocks * scale + 20;
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < blocks; x++) {
				int lit = field.level(x, 15 - y, 13);
				int base = ((x + y) & 1) == 0 ? 0xFF6E6E6E : 0xFF656565;
				cell.fill(4 + x * scale, wallTop + y * scale, scale, scale, lit(base, lit, field.tint(x, 15 - y, 13)));
			}
		}
		cell.label(title, 4, 4);
		cell.label(when, 4, 20);
		cell.label("floor from above", 4, top + blocks * scale + 4);
		cell.label("wall 3 blocks away", 4, wallTop + 16 * scale + 4);
		return cell;
	}

	/** A stone texel in a dark cave lit to {@code level}, using Minecraft's light curve and the light's tint. */
	private static int lit(int base, int level, int tint) {
		float brightness = level / 15.0F;
		brightness = brightness / (4.0F - 3.0F * brightness);
		brightness = 0.05F + 0.95F * brightness;
		int r = Math.round(((base >> 16) & 255) * brightness * 1.4F);
		int g = Math.round(((base >> 8) & 255) * brightness * 1.4F);
		int b = Math.round((base & 255) * brightness * 1.4F);
		int argb = 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
		return DynamicLightField.applyTint(argb, tint, 0.85F) | 0xFF000000;
	}

	private static double clamp01(double value) {
		return Math.max(0, Math.min(1, value));
	}

	private static int pack(float r, float g, float b) {
		return 0xFF000000 | channel(r) << 16 | channel(g) << 8 | channel(b);
	}

	private static int channel(float value) {
		return Math.max(0, Math.min(255, Math.round(value * 255)));
	}
}
