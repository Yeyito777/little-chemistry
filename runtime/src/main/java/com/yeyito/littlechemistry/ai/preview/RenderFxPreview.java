package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.DynamicBeamKind;
import com.yeyito.littlechemistry.content.DynamicBeamStyle;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicGlowLayer;
import com.yeyito.littlechemistry.content.DynamicItemTexture;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.DynamicRigExpression;
import com.yeyito.littlechemistry.content.DynamicTextureAnimation;
import com.yeyito.littlechemistry.content.DynamicTextureAsset;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTrailTrigger;
import com.yeyito.littlechemistry.renderfx.BeamGeometry;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The render-effects sheets: glow layers lit at night, intensity over time, animation frames, and beam styles. */
final class RenderFxPreview {
	static final int CELL = 288;
	/** How bright an unlit texture reads at night next to a glow (Minecraft's darkest outdoor light is ~0.05-0.2). */
	static final float NIGHT = 0.22F;
	private static final int NIGHT_SKY = 0xFF10141C;
	private static final int DAY_SKY = 0xFF8FA6C8;
	private static final double CURVE_SECONDS = 8.0;

	private RenderFxPreview() {
	}

	static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		DynamicRenderFx fx = content.renderFx();
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (fx.isEmpty()) return sheets;
		Map<String, PreviewTexture> textures = textures(content);
		if (!fx.glows().isEmpty() || !fx.animations().isEmpty()) {
			List<PreviewImage> rows = new ArrayList<>();
			for (DynamicGlowLayer glow : fx.glows()) rows.add(glowRow(glow, textures.get(glow.target())));
			for (DynamicTextureAnimation animation : fx.animations()) rows.add(animationRow(animation));
			PreviewImage.grid(rows, 1).writePng(directory.resolve("renderfx.png"));
			sheets.add(new ContentPreview.Sheet("renderfx.png", "each glow layer: its base texture, the glow layer, the "
					+ "texture at night with the glow at full intensity, and the intensity over " + (int) CURVE_SECONDS
					+ " s (midnight; yellow = every state on, grey = off); then each animation's frames with their ticks"));
			PreviewMesh mesh = mesh(content);
			if (!fx.glows().isEmpty() && mesh != null) {
				PreviewRenderer.sheet(night(mesh, fx, textures), views(content), 320, 2)
						.writePng(directory.resolve("renderfx-night.png"));
				sheets.add(new ContentPreview.Sheet("renderfx-night.png", "the model at night (unlit texture at "
						+ Math.round(NIGHT * 100) + "% light) with every glow layer at full intensity"));
			}
		}
		if (!fx.beams().isEmpty()) {
			List<PreviewImage> cells = new ArrayList<>();
			for (DynamicBeamStyle style : fx.beams()) cells.add(beamCell(style));
			PreviewImage.grid(cells, Math.min(3, cells.size())).writePng(directory.resolve("beams.png"));
			sheets.add(new ContentPreview.Sheet("beams.png", "each beam style drawn over 6 blocks as it looks (arcs and "
					+ "ropes at 0.5 s, side view, glow styles on a night sky), trails behind an anchor moving along a "
					+ "curve (head right), swing trails as the blade sweep seen from in front of the holder"));
		}
		return sheets;
	}

	/** Every texture a glow or animation may target, by its hash (the same hashes the runtime matches). */
	static Map<String, PreviewTexture> textures(GeneratedContentSpec content) throws IOException {
		Map<String, PreviewTexture> map = new HashMap<>();
		if (content.texture() != null) put(map, DynamicTextureAsset.sha256(content.texture().renderPng()), content.texture());
		if (content.armorDisplayTexture() != null) {
			var sheet = content.armorDisplayTexture();
			String hash = DynamicTextureAsset.sha256(sheet.renderPng());
			map.put(hash, new PreviewTexture(hash, 64, 32, sheet.argb()));
		}
		if (content.blockModel() != null) for (DynamicBlockTexture t : content.blockModel().textures()) put(map, t.hash(), t.texture());
		if (content.entityModel() != null) for (DynamicBlockTexture t : content.entityModel().textures()) put(map, t.hash(), t.texture());
		if (content.itemVisuals() != null) {
			for (DynamicItemTexture state : content.itemVisuals().states()) put(map, state.hash(), state.texture());
			var held = content.itemVisuals().heldModel();
			if (held != null) put(map, held.skin().hash(), held.skin().texture());
		}
		if (content.armorGeometry() != null && content.armorGeometry().skin() != null) {
			put(map, content.armorGeometry().skin().hash(), content.armorGeometry().skin().texture());
		}
		for (DynamicGlowLayer glow : content.renderFx().glows()) {
			put(map, DynamicTextureAsset.sha256(glow.texture().renderPng()), glow.texture());
		}
		return map;
	}

	private static void put(Map<String, PreviewTexture> map, String hash, DynamicTextureSpec texture) {
		map.put(hash, ContentPreviewMeshes.texture(hash, texture));
	}

	/** {@code base} at night light with {@code glow} painted over it full-bright at {@code intensity}. */
	static int[] composite(int[] base, int[] glow, float intensity) {
		int[] out = new int[base.length];
		for (int index = 0; index < base.length; index++) {
			int b = base[index];
			int lit = b & 0xFF000000 | channel(b >> 16, NIGHT) << 16 | channel(b >> 8, NIGHT) << 8 | channel(b, NIGHT);
			int g = glow[index];
			int alpha = Math.round((g >>> 24) * Math.clamp(intensity, 0F, 1F));
			if ((b >>> 24) == 0 || alpha == 0) {
				out[index] = lit;
				continue;
			}
			out[index] = b & 0xFF000000 | PreviewImage.blend(lit, g, alpha) & 0xFFFFFF;
		}
		return out;
	}

	private static int channel(int value, float scale) {
		return Math.round((value & 0xFF) * scale);
	}

	/** Intensity at {@code seconds}, midnight, seed 0, every state at {@code state}. */
	static double intensity(DynamicGlowLayer glow, double seconds, double state) {
		DynamicRigExpression expression = DynamicGlowLayer.parse(glow.intensity(), glow.stateNames());
		double[] sources = new double[DynamicGlowLayer.SOURCE_COUNT + glow.stateNames().size()];
		sources[0] = seconds;
		sources[1] = 0.5;
		sources[2] = 0;
		for (int index = DynamicGlowLayer.SOURCE_COUNT; index < sources.length; index++) sources[index] = state;
		return Math.clamp(expression.evaluate(sources), 0.0, 1.0);
	}

	private static PreviewImage glowRow(DynamicGlowLayer glow, PreviewTexture base) {
		List<PreviewImage> cells = new ArrayList<>();
		PreviewTexture layer = ContentPreviewMeshes.texture("glow", glow.texture());
		if (base != null) cells.add(textureCell("base", base, PreviewImage.BACKGROUND, true));
		cells.add(textureCell("glow layer", layer, PreviewImage.BACKGROUND, true));
		if (base != null) {
			PreviewTexture night = new PreviewTexture("night", base.width(), base.height(),
					composite(base.argb(), layer.argb(), 1.0F));
			cells.add(textureCell("night + glow", night, NIGHT_SKY, false));
		}
		cells.add(curve(glow));
		return PreviewImage.grid(cells, cells.size());
	}

	private static PreviewImage animationRow(DynamicTextureAnimation animation) {
		List<PreviewImage> cells = new ArrayList<>();
		for (int frame = 0; frame < animation.frames().size(); frame++) {
			PreviewTexture texture = ContentPreviewMeshes.texture("f" + frame, animation.frames().get(frame));
			cells.add(textureCell("frame " + frame + " " + animation.ticks(frame) + "t", texture,
					PreviewImage.BACKGROUND, true));
		}
		if (animation.interpolate() && animation.frames().size() > 1) {
			int[] a = animation.frames().get(0).argb();
			int[] b = animation.frames().get(1).argb();
			int[] blended = new int[a.length];
			for (int index = 0; index < a.length; index++) blended[index] = BeamGeometry.lerpColor(a[index], b[index], 0.5);
			cells.add(textureCell("half 0-1", new PreviewTexture("blend", animation.width(), animation.height(), blended),
					PreviewImage.BACKGROUND, true));
		}
		PreviewImage grid = PreviewImage.grid(cells, Math.min(6, cells.size()));
		PreviewImage titled = new PreviewImage(grid.width(), grid.height() + 16, PreviewImage.BACKGROUND);
		titled.blit(grid, 0, 16);
		titled.label("animation " + animation.cycleTicks() + "t cycle" + (animation.interpolate() ? " blended" : ""), 4, 2);
		return titled;
	}

	private static PreviewImage textureCell(String label, PreviewTexture texture, int background, boolean checker) {
		PreviewImage cell = new PreviewImage(CELL, CELL, background);
		int texel = Math.max(1, (CELL - 32) / Math.max(texture.width(), texture.height()));
		cell.texture(texture, (CELL - texture.width() * texel) / 2, (CELL - texture.height() * texel) / 2 + 8, texel,
				checker);
		cell.label(label, 6, 6);
		return cell;
	}

	private static PreviewImage curve(DynamicGlowLayer glow) {
		PreviewImage cell = new PreviewImage(CELL, CELL, 0xFF202428);
		int left = 16;
		int right = CELL - 12;
		int top = 40;
		int bottom = CELL - 30;
		cell.fill(left, top, right - left, 1, 0xFF505860);
		cell.fill(left, bottom, right - left, 1, 0xFF505860);
		cell.fill(left, (top + bottom) / 2, right - left, 1, 0xFF353B42);
		for (int second = 0; second <= CURVE_SECONDS; second++) {
			int x = left + (int) Math.round(second / CURVE_SECONDS * (right - left));
			cell.fill(x, bottom, 1, 4, 0xFF808890);
		}
		boolean states = !glow.stateNames().isEmpty();
		for (int pass = states ? 0 : 1; pass < 2; pass++) {
			int color = pass == 0 ? 0xFF8A8A8A : 0xFFFFD84A;
			int previous = -1;
			for (int x = left; x <= right; x++) {
				double seconds = (x - left) / (double) (right - left) * CURVE_SECONDS;
				int y = bottom - (int) Math.round(intensity(glow, seconds, pass) * (bottom - top));
				int from = previous < 0 ? y : previous;
				cell.fill(x, Math.min(from, y), 2, Math.abs(from - y) + 2, color);
				previous = y;
			}
		}
		cell.label("intensity 0-" + (int) CURVE_SECONDS + "s", 6, 6);
		cell.label("1", 4, top - 4);
		cell.label("0", 4, bottom - 4);
		return cell;
	}

	private static PreviewMesh mesh(GeneratedContentSpec content) {
		if (content.entity() != null && content.entityModel() != null) {
			return ContentPreviewMeshes.entity(content.entityModel(), content.entity().width(), content.entity().height());
		}
		if (content.block() != null && content.blockModel() != null) {
			var assembly = content.block().assembly() == null ? null : content.block().assembly().initialVariant();
			return ContentPreviewMeshes.block(content.block().shape(), content.blockModel(), assembly, null);
		}
		if (content.armor() != null && content.armorDisplayTexture() != null) {
			return ContentPreviewMeshes.armor(content.armor().slot(), content.armorDisplayTexture(),
					content.armorGeometry());
		}
		return null;
	}

	private static List<PreviewRenderer.View> views(GeneratedContentSpec content) {
		return content.block() != null && content.entity() == null ? PreviewRenderer.BLOCK_VIEWS
				: PreviewRenderer.ENTITY_VIEWS;
	}

	/** {@code mesh} with every texture darkened to night and each glow base replaced by its lit composite. */
	static PreviewMesh night(PreviewMesh mesh, DynamicRenderFx fx, Map<String, PreviewTexture> textures) {
		Map<String, PreviewTexture> swapped = new HashMap<>();
		for (var entry : mesh.textures().entrySet()) {
			PreviewTexture texture = entry.getValue();
			int[] pixels = null;
			for (DynamicGlowLayer glow : fx.glows()) {
				PreviewTexture base = textures.get(glow.target());
				if (base != null && base.width() == texture.width() && base.height() == texture.height()
						&& Arrays.equals(base.argb(), texture.argb())) {
					pixels = composite(texture.argb(), glow.texture().argb(), 1.0F);
					break;
				}
			}
			if (pixels == null) pixels = composite(texture.argb(), new int[texture.argb().length], 0F);
			swapped.put(entry.getKey(), new PreviewTexture(texture.id(), texture.width(), texture.height(), pixels));
		}
		return new PreviewMesh(mesh.quads(), swapped);
	}

	// ---------------------------------------------------------------- beams

	private static PreviewImage beamCell(DynamicBeamStyle style) {
		PreviewImage cell = new PreviewImage(CELL, CELL, style.glow() ? NIGHT_SKY : DAY_SKY);
		double scale = CELL / 7.5;
		int[] texture = style.texture() == null ? null : style.texture().argb();
		int textureWidth = style.texture() == null ? 0 : style.texture().width();
		int textureHeight = style.texture() == null ? 0 : style.texture().height();
		Ribbon ribbon = new Ribbon(cell, style, texture, textureWidth, textureHeight, scale);
		String what;
		if (style.kind() == DynamicBeamKind.TRAIL && style.trigger() == DynamicTrailTrigger.SWING) {
			// Seen from in front of a holder at the origin looking at the camera (-Z), eyes 1.62 up.
			double[] eye = {0, 1.62, 0};
			int steps = 16;
			double[] tips = new double[(steps + 1) * 3];
			double[] inners = new double[(steps + 1) * 3];
			float[] ages = new float[steps + 1];
			for (int step = 0; step <= steps; step++) {
				double progress = step / (double) steps;
				double[] blade = BeamGeometry.swingBlade(eye, 180F, 0F, progress, style.width());
				System.arraycopy(blade, 0, tips, step * 3, 3);
				System.arraycopy(blade, 3, inners, step * 3, 3);
				ages[step] = (float) (1 - progress);
			}
			ribbon.band(tips, inners, ages, 1.0);
			what = "swing sweep";
		} else if (style.kind() == DynamicBeamKind.TRAIL) {
			int count = 24;
			double[] points = new double[count * 3];
			float[] ages = new float[count];
			for (int index = 0; index < count; index++) {
				double t = index / (double) (count - 1);
				points[index * 3] = 3 - 6 * t;
				points[index * 3 + 1] = 1.2 * Math.sin(t * Math.PI * 1.5);
				ages[index] = (float) t;
			}
			ribbon.strip(points, ages, 1.0F, 1.0F, 0);
			what = "trail " + style.trailTicks() + "t";
		} else {
			double[] a = {-3, style.kind() == DynamicBeamKind.ROPE ? 1 : 0, 0};
			double[] b = {3, style.kind() == DynamicBeamKind.ROPE ? 1 : 0, 0};
			for (BeamGeometry.Strand strand : BeamGeometry.strands(style, a, b, 0.5, 12345)) {
				ribbon.strip(strand.points(), null, strand.widthScale(), strand.alphaScale(), 0.5);
			}
			what = style.kind().serializedName() + (style.durationTicks() == 0 ? " held" : " " + style.durationTicks() + "t");
		}
		cell.label(style.id() + " " + what, 6, 6);
		return cell;
	}

	/** A small 2D ribbon rasterizer: side view (x right, y up, z ignored), alpha-blended over the cell. */
	private record Ribbon(PreviewImage image, DynamicBeamStyle style, int[] texture, int textureWidth,
			int textureHeight, double scale) {
		void strip(double[] points, float[] ages, float widthScale, float alphaScale, double seconds) {
			int count = points.length / 3;
			if (count < 2) return;
			double[] distance = new double[count];
			for (int index = 1; index < count; index++) {
				distance[index] = distance[index - 1] + Math.hypot(points[index * 3] - points[index * 3 - 3],
						points[index * 3 + 1] - points[index * 3 - 2]);
			}
			double total = Math.max(1e-6, distance[count - 1]);
			float[] layers = style.glow() ? new float[] {2.4F, 1.0F} : new float[] {1.0F};
			float[] layerAlpha = style.glow() ? new float[] {0.32F, 1.0F} : new float[] {1.0F};
			for (int layer = 0; layer < layers.length; layer++) {
				double[][] corners = new double[count][];
				for (int index = 0; index < count; index++) {
					int previous = Math.max(0, index - 1);
					int next = Math.min(count - 1, index + 1);
					double tx = points[next * 3] - points[previous * 3];
					double ty = points[next * 3 + 1] - points[previous * 3 + 1];
					double length = Math.max(1e-9, Math.hypot(tx, ty));
					double age = ages == null ? distance[index] / total : ages[index];
					double width = (style.width() + (style.endWidth() - style.width()) * age) * layers[layer] * widthScale;
					double nx = -ty / length * width * 0.5;
					double ny = tx / length * width * 0.5;
					corners[index] = new double[] {points[index * 3] - nx, points[index * 3 + 1] - ny,
							points[index * 3] + nx, points[index * 3 + 1] + ny, age,
							distance[index] / Math.max(0.05, style.width() * 4) - style.scroll() * seconds};
				}
				for (int index = 0; index < count - 1; index++) {
					double[] p = corners[index];
					double[] q = corners[index + 1];
					quad(new double[] {p[0], p[1], q[0], q[1], q[2], q[3], p[2], p[3]},
							new double[] {p[4], q[4], q[4], p[4]}, new double[] {p[5], q[5], q[5], p[5]},
							new double[] {0, 0, 1, 1}, layerAlpha[layer] * alphaScale);
				}
			}
		}

		void band(double[] tips, double[] inners, float[] ages, double alphaScale) {
			int count = tips.length / 3;
			for (int index = 0; index < count - 1; index++) {
				int next = index + 1;
				quad(new double[] {inners[index * 3], inners[index * 3 + 1], tips[index * 3], tips[index * 3 + 1],
								tips[next * 3], tips[next * 3 + 1], inners[next * 3], inners[next * 3 + 1]},
						new double[] {ages[index], ages[index], ages[next], ages[next]},
						new double[] {ages[index], ages[index], ages[next], ages[next]},
						new double[] {0, 0.5, 0.5, 0}, alphaScale);
			}
		}

		/** Corners in order (x, y pairs, blocks); per-corner age (colour/width), u, v. */
		private void quad(double[] xy, double[] age, double[] u, double[] v, double alphaScale) {
			triangle(xy, age, u, v, 0, 1, 2, alphaScale);
			triangle(xy, age, u, v, 0, 2, 3, alphaScale);
		}

		private void triangle(double[] xy, double[] age, double[] u, double[] v, int a, int b, int c, double alphaScale) {
			double ax = sx(xy[a * 2]);
			double ay = sy(xy[a * 2 + 1]);
			double bx = sx(xy[b * 2]);
			double by = sy(xy[b * 2 + 1]);
			double cx = sx(xy[c * 2]);
			double cy = sy(xy[c * 2 + 1]);
			double area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
			if (Math.abs(area) < 1e-9) return;
			int minX = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx))));
			int maxX = Math.min(image.width() - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
			int minY = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy))));
			int maxY = Math.min(image.height() - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
			for (int y = minY; y <= maxY; y++) for (int x = minX; x <= maxX; x++) {
				double px = x + 0.5;
				double py = y + 0.5;
				double wa = ((bx - px) * (cy - py) - (by - py) * (cx - px)) / area;
				double wb = ((cx - px) * (ay - py) - (cy - py) * (ax - px)) / area;
				double wc = 1 - wa - wb;
				if (wa < 0 || wb < 0 || wc < 0) continue;
				double t = wa * age[a] + wb * age[b] + wc * age[c];
				double tu = wa * u[a] + wb * u[b] + wc * u[c];
				double tv = wa * v[a] + wb * v[b] + wc * v[c];
				int color = BeamGeometry.lerpColor(style.color(), style.endColor(), t);
				int sample = sample(tu, tv);
				int red = (color >> 16 & 255) * (sample >> 16 & 255) / 255;
				int green = (color >> 8 & 255) * (sample >> 8 & 255) / 255;
				int blue = (color & 255) * (sample & 255) / 255;
				int alpha = (int) Math.round((color >>> 24) * (sample >>> 24) / 255.0 * alphaScale);
				if (alpha <= 0) continue;
				int base = image.get(x, y);
				int rgb = red << 16 | green << 8 | blue;
				image.set(x, y, PreviewImage.blend(base, rgb, Math.min(255, alpha)));
			}
		}

		/** The style's texture, or the runtime's soft default (bright core, transparent edges across v). */
		private int sample(double u, double v) {
			if (texture == null) {
				double across = Math.abs(v * 2 - 1);
				int alpha = (int) Math.round(255 * Math.pow(Math.max(0, 1 - across), 1.4));
				return alpha << 24 | 0xFFFFFF;
			}
			int x = Math.floorMod((int) Math.floor(u * textureWidth), textureWidth);
			int y = Math.min(textureHeight - 1, Math.max(0, (int) Math.floor(v * textureHeight)));
			return texture[y * textureWidth + x];
		}

		private double sx(double x) {
			return image.width() / 2.0 + x * scale;
		}

		private double sy(double y) {
			return image.height() / 2.0 + 16 - y * scale;
		}
	}
}
