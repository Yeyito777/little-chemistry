package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicEntityMovement;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;
import com.yeyito.littlechemistry.content.DynamicVehicleSeat;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.creature.DynamicBossPhase;
import com.yeyito.littlechemistry.creature.DynamicBossSpec;
import com.yeyito.littlechemistry.creature.DynamicCreatureSpec;
import com.yeyito.littlechemistry.creature.DynamicMountSpec;
import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import net.minecraft.world.BossEvent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** {@code creature.png}: boss bar and phases, adult beside baby, the swim/flight tilt, and mount seats. */
public final class CreaturePreview {
	private static final int CELL = 320;
	private static final PreviewRenderer.View SIDE = new PreviewRenderer.View("right side - front at right", 90, 8);
	private static final int SEAT_RGB = 0xFFFF3030;

	private CreaturePreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		DynamicEntityProperties entity = content.entity();
		if (entity == null || content.entityModel() == null || entity.movement() == DynamicEntityMovement.VEHICLE) {
			return List.of();
		}
		DynamicCreatureSpec spec = entity.creatureSpec();
		DynamicMovementStyle style = entity.style();
		boolean tilts = style.swims() && style != DynamicMovementStyle.AMPHIBIOUS || style == DynamicMovementStyle.GLIDE
				|| style == DynamicMovementStyle.BIRD || spec.mount() != null && (spec.mount().fly() || spec.mount().swim());
		if (spec.isEmpty() && !tilts) return List.of();
		PreviewMesh base = ContentPreviewMeshes.entity(content.entityModel(), entity.width(), entity.height());
		List<PreviewImage> cells = new ArrayList<>();
		List<String> notes = new ArrayList<>();
		if (spec.boss() != null) {
			cells.add(bossBars(spec.boss()));
			notes.add("boss bars as players see them at each phase threshold");
		}
		if (spec.breeding() != null) {
			float scale = (float) spec.breeding().babyScale();
			PreviewMesh pair = merge(base, translate(scale(base, scale), 0, 0, -extentZ(base) * 0.5F - extentZ(base) * scale - 6));
			cells.add(labelled(PreviewRenderer.sheet(pair, List.of(SIDE), CELL, 1),
					String.format(Locale.ROOT, "adult and baby x%.2f", scale)));
			notes.add("the adult beside a baby at babyScale (same scale)");
		}
		if (tilts) {
			float height = entity.height() * 8.0F;
			PreviewMesh dive = rotateX(base, 30.0F, height);
			PreviewMesh bank = rotateZ(base, -30.0F, height);
			cells.add(labelled(PreviewRenderer.sheet(dive, List.of(SIDE), CELL, 1), style.serializedName()
					+ " diving 30 deg"));
			cells.add(labelled(PreviewRenderer.sheet(bank, List.of(new PreviewRenderer.View("front", 0, 8)), CELL, 1),
					"banking right 30 deg"));
			notes.add("the whole-body tilt the engine adds while it " + (style.swims() ? "swims" : "flies")
					+ " (nose down 30 deg, banked 30 deg); the rig should look right level");
		}
		if (spec.mount() != null) {
			PreviewMesh seated = merge(base, seats(spec.mount()));
			cells.add(labelled(PreviewRenderer.sheet(seated, List.of(SIDE), CELL, 1), "seats (red: first steers)"));
			cells.add(labelled(PreviewRenderer.sheet(seated, List.of(new PreviewRenderer.View("above", 35, 55)), CELL, 1),
					mountText(spec.mount())));
			notes.add("mount seats as red markers where riders' hips go");
		}
		if (cells.isEmpty()) return List.of();
		PreviewImage.grid(cells, 2).writePng(directory.resolve("creature.png"));
		return List.of(new ContentPreview.Sheet("creature.png", String.join("; ", notes)));
	}

	private static String mountText(DynamicMountSpec mount) {
		return String.format(Locale.ROOT, "%.0f b/s jump %.1f%s%s%s", mount.speed(), mount.jump(),
				mount.fly() ? " fly" : "", mount.swim() ? " swim" : "", mount.saddle() ? " saddle" : "");
	}

	static PreviewImage bossBars(DynamicBossSpec boss) {
		List<DynamicBossPhase> phases = boss.phases().isEmpty() ? List.of(DynamicBossPhase.of("", 1.0)) : boss.phases();
		int width = CELL * 2 + 4;
		int rowHeight = 46;
		PreviewImage image = new PreviewImage(width, 40 + rowHeight * phases.size(), 0xFF1E2228);
		image.label("boss bar " + boss.color().toLowerCase(Locale.ROOT) + " " + boss.overlay().toLowerCase(Locale.ROOT)
				+ (boss.arenaRadius() > 0 ? String.format(Locale.ROOT, " arena %.0f", boss.arenaRadius()) : " roams")
				+ (boss.music() != null ? " music " + boss.music() : ""), 6, 6);
		int y = 34;
		for (DynamicBossPhase phase : phases) {
			String color = phase.color() != null ? phase.color() : boss.color();
			StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "%s at %.0f%%", phase.name(),
					phase.belowHealth() * 100));
			if (phase.speedMultiplier() != 1.0) text.append(String.format(Locale.ROOT, " speed x%.1f", phase.speedMultiplier()));
			if (phase.damageMultiplier() != 1.0) text.append(String.format(Locale.ROOT, " dmg x%.1f", phase.damageMultiplier()));
			if (phase.shieldSeconds() > 0) text.append(" shield ").append(phase.shieldSeconds()).append("s");
			if (phase.minions() != null) text.append(" +").append(phase.minions().count()).append(' ')
					.append(phase.minions().entity().getPath());
			image.text(text.toString(), 6, y, 0xFFFFFFFF);
			drawBar(image, 6, y + 16, DynamicBossSpec.color(color), DynamicBossSpec.overlay(boss.overlay()),
					(float) phase.belowHealth());
			y += rowHeight;
		}
		return image;
	}

	/** Vanilla's 182x5 bar at 3x: dim track, filled part in the colour, notch marks. */
	private static void drawBar(PreviewImage image, int x, int y, BossEvent.BossBarColor color,
			BossEvent.BossBarOverlay overlay, float progress) {
		int scale = 3;
		int width = 182 * scale;
		int rgb = switch (color) {
			case PINK -> 0xFFEC00B8;
			case BLUE -> 0xFF00B7EC;
			case RED -> 0xFFEC3500;
			case GREEN -> 0xFF1DEC00;
			case YELLOW -> 0xFFE9EC00;
			case PURPLE -> 0xFF7B00EC;
			case WHITE -> 0xFFECECEC;
		};
		image.fill(x, y, width, 5 * scale, dim(rgb));
		image.fill(x, y, Math.round(width * progress), 5 * scale, rgb);
		int notches = switch (overlay) {
			case NOTCHED_6 -> 6;
			case NOTCHED_10 -> 10;
			case NOTCHED_12 -> 12;
			case NOTCHED_20 -> 20;
			default -> 0;
		};
		for (int notch = 1; notch < notches; notch++) {
			image.fill(x + width * notch / notches - 1, y + scale, 2, 3 * scale, 0xFF202020);
		}
	}

	private static int dim(int rgb) {
		int r = (rgb >> 16 & 0xFF) / 4;
		int g = (rgb >> 8 & 0xFF) / 4;
		int b = (rgb & 0xFF) / 4;
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static PreviewImage labelled(PreviewImage image, String label) {
		image.fill(0, image.height() - 22, image.width(), 22, 0xFF303030);
		image.label(label, 6, image.height() - 18);
		return image;
	}

	private static PreviewMesh seats(DynamicMountSpec mount) {
		List<PreviewQuad> quads = new ArrayList<>();
		for (DynamicVehicleSeat seat : mount.seats()) {
			float size = seat == mount.seats().getFirst() ? 3 : 2;
			box(quads, (float) seat.x() * 16, (float) seat.y() * 16, (float) -seat.z() * 16, size);
		}
		return new PreviewMesh(quads, Map.of("seat", new PreviewTexture("seat", 1, 1, new int[] {SEAT_RGB})));
	}

	private static void box(List<PreviewQuad> quads, float cx, float cy, float cz, float half) {
		float[][] corners = new float[8][];
		for (int index = 0; index < 8; index++) {
			corners[index] = new float[] {cx + ((index & 1) == 0 ? -half : half), cy + ((index & 2) == 0 ? -half : half),
					cz + ((index & 4) == 0 ? -half : half)};
		}
		int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
		for (int[] face : faces) {
			float[] xyz = new float[12];
			for (int corner = 0; corner < 4; corner++) System.arraycopy(corners[face[corner]], 0, xyz, corner * 3, 3);
			quads.add(new PreviewQuad(xyz, new float[] {0, 0, 1, 0, 1, 1, 0, 1}, "seat", false));
		}
	}

	private static float extentZ(PreviewMesh mesh) {
		float min = Float.MAX_VALUE;
		float max = -Float.MAX_VALUE;
		for (PreviewQuad quad : mesh.quads()) for (int corner = 0; corner < 4; corner++) {
			min = Math.min(min, quad.xyz()[corner * 3 + 2]);
			max = Math.max(max, quad.xyz()[corner * 3 + 2]);
		}
		return min > max ? 16 : max - min;
	}

	private interface PointMap {
		void apply(float[] point);
	}

	private static PreviewMesh map(PreviewMesh mesh, PointMap map) {
		List<PreviewQuad> quads = new ArrayList<>();
		float[] point = new float[3];
		for (PreviewQuad quad : mesh.quads()) {
			float[] xyz = quad.xyz().clone();
			for (int corner = 0; corner < 4; corner++) {
				System.arraycopy(xyz, corner * 3, point, 0, 3);
				map.apply(point);
				System.arraycopy(point, 0, xyz, corner * 3, 3);
			}
			quads.add(new PreviewQuad(xyz, quad.uv(), quad.texture(), quad.shade()));
		}
		return new PreviewMesh(quads, mesh.textures());
	}

	static PreviewMesh scale(PreviewMesh mesh, float factor) {
		return map(mesh, point -> {
			point[0] *= factor;
			point[1] *= factor;
			point[2] *= factor;
		});
	}

	static PreviewMesh translate(PreviewMesh mesh, float x, float y, float z) {
		return map(mesh, point -> {
			point[0] += x;
			point[1] += y;
			point[2] += z;
		});
	}

	/** Nose (-Z) down by {@code degrees} about the body's middle height. */
	static PreviewMesh rotateX(PreviewMesh mesh, float degrees, float pivotY) {
		double radians = Math.toRadians(degrees);
		float cos = (float) Math.cos(radians);
		float sin = (float) Math.sin(radians);
		return map(mesh, point -> {
			float y = point[1] - pivotY;
			float z = point[2];
			point[1] = y * cos + z * sin + pivotY;
			point[2] = -y * sin + z * cos;
		});
	}

	/** Bank: the right side (+X) down by {@code -degrees}. */
	static PreviewMesh rotateZ(PreviewMesh mesh, float degrees, float pivotY) {
		double radians = Math.toRadians(degrees);
		float cos = (float) Math.cos(radians);
		float sin = (float) Math.sin(radians);
		return map(mesh, point -> {
			float x = point[0];
			float y = point[1] - pivotY;
			point[0] = x * cos - y * sin;
			point[1] = x * sin + y * cos + pivotY;
		});
	}

	static PreviewMesh merge(PreviewMesh first, PreviewMesh second) {
		List<PreviewQuad> quads = new ArrayList<>(first.quads());
		quads.addAll(second.quads());
		Map<String, PreviewTexture> textures = new HashMap<>(first.textures());
		textures.putAll(second.textures());
		return new PreviewMesh(quads, textures);
	}
}
