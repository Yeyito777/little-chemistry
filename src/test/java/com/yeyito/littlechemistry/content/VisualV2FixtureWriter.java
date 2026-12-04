package com.yeyito.littlechemistry.content;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
import com.yeyito.littlechemistry.ai.preview.ContentPreviewMeshes;
import com.yeyito.littlechemistry.ai.preview.PreviewRenderer;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Dev-only: writes hand-authored v2 definitions (built through the same factory API the AI uses) for in-game checks.
 * Runs only with env {@code LC_VISUAL_FIXTURES=<out.json>} and {@code LC_VISUAL_BASE=<live dynamic-content.json>}
 * (optionally {@code LC_VISUAL_PREVIEW=<dir>} for preview sheets),
 * whose definitions donate mechanics and behavior.
 */
final class VisualV2FixtureWriter {
	private static final String KEYS = "0123456789ABCDEF";

	@Test
	void writeFixtures() throws Exception {
		String out = System.getenv("LC_VISUAL_FIXTURES");
		String base = System.getenv("LC_VISUAL_BASE");
		Assumptions.assumeTrue(out != null && base != null, "fixture writer is opt-in");
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		var decoded = DynamicContentJson.decode(Files.readAllBytes(Path.of(base)));
		List<DynamicContentDefinition> fixtures = List.of(jet(find(decoded, "jet_water_bomber")),
				ram(find(decoded, "stone_sentinel")), block(find(decoded, "oak_ramp")),
				jetpack(find(decoded, "water_gas_jetpack")));
		JsonArray result = new JsonArray();
		for (DynamicContentDefinition fixture : fixtures) result.add(DynamicContentJson.encodeDefinition(fixture));
		String previews = System.getenv("LC_VISUAL_PREVIEW");
		if (previews != null) {
			for (DynamicContentDefinition fixture : fixtures) preview(fixture, Path.of(previews));
		}
		Files.writeString(Path.of(out), new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
	}

	/** The same headless sheets the generation agent reads, for eyeballing the adapters against in-game shots. */
	private static void preview(DynamicContentDefinition definition, Path directory) throws Exception {
		Files.createDirectories(directory);
		String name = definition.name();
		if (definition.entityModel() != null) {
			for (boolean moving : new boolean[] {false, true}) {
				PreviewRenderer.sheet(ContentPreviewMeshes.entity(definition.entityModel(), definition.entity().width(),
						definition.entity().height(), moving), PreviewRenderer.ENTITY_VIEWS, 320, 2)
						.writePng(directory.resolve(name + (moving ? "-moving" : "") + ".png"));
			}
		}
		if (definition.blockModel() != null) {
			PreviewRenderer.sheet(ContentPreviewMeshes.block(definition.block().shape(), definition.blockModel(), null,
					null), PreviewRenderer.BLOCK_VIEWS, 320, 2).writePng(directory.resolve(name + ".png"));
		}
		if (definition.armorGeometry() != null) {
			for (boolean moving : new boolean[] {false, true}) {
				PreviewRenderer.sheet(ContentPreviewMeshes.armor(definition.armor().slot(),
						definition.armorDisplayTexture(), definition.armorGeometry(), moving), PreviewRenderer.ENTITY_VIEWS,
						320, 2).writePng(directory.resolve(name + (moving ? "-moving" : "") + ".png"));
			}
		}
	}

	private static DynamicContentDefinition find(DynamicContentJson.Decoded decoded, String name) {
		return decoded.definitions().stream().filter(definition -> definition.name().equals(name)).findFirst().orElseThrow();
	}

	private static DynamicContentDefinition withEntityModel(DynamicContentDefinition base, String name, String display,
			DynamicEntityModel model) {
		return new DynamicContentDefinition(base.type(), name, display, base.description(), base.rarityTier(),
				base.textureSeed() + 1, base.textureHash(), base.texture(), null, null, null, null, null,
				base.behaviorSource(), null, base.customParticles(), null, base.entity(), model, DynamicItemVisuals.NONE,
				null, null);
	}

	// ---------------------------------------------------------------- jet

	private static DynamicContentDefinition jet(DynamicContentDefinition base) throws Exception {
		Atlas atlas = new Atlas(List.of(
				"F4F6F8FF", "C9CED6FF", "8C939EFF",   // 0-2 white hull
				"D0342CFF", "9E2620FF", "6E1A16FF",   // 3-5 red trim
				"9FD8FF80", "6FB4E880", "3F7FB880",   // 6-8 translucent canopy glass
				"4A4F58FF", "34383FFF", "22252AFF",   // 9-11 dark metal
				"FFD25AC0", "FF8A2AA0", "FF5A1A80",   // 12-14 translucent flame
				"F2C230FF"));                         // 15 yellow
		DynamicRigBuilder rig = new DynamicRigBuilder();
		var body = rig.bone("body", null).pivot(0, 14, 0);
		atlas.box(body, -5, -5, -28, 10, 10, 56, 0);
		atlas.box(body, -3.5F, -3.5F, -34, 7, 7, 6, 0);
		atlas.box(body, -1.5F, -1.5F, -37, 3, 3, 3, 3);
		atlas.box(body, -5, -1, -26, 10, 2, 52, 3, 0.15F);
		atlas.box(body, -3.5F, -9, -22, 7, 4, 12, 6);
		var wingL = rig.bone("wing_l", "body").pivot(5, 1, -2).rotation(0, -25, -4);
		atlas.box(wingL, 0, -0.75F, -6, 30, 1.5F, 12, 0);
		atlas.box(wingL, 27, -1, -6, 3, 2, 12, 3);
		var wingR = rig.bone("wing_r", "body").pivot(-5, 1, -2).rotation(0, 25, 4);
		atlas.box(wingR, -30, -0.75F, -6, 30, 1.5F, 12, 0);
		atlas.box(wingR, -30, -1, -6, 3, 2, 12, 3);
		var fin = rig.bone("fin", "body").pivot(0, -5, 24).rotation(-25, 0, 0);
		atlas.box(fin, -0.75F, -14, -4, 1.5F, 14, 8, 0);
		atlas.box(fin, -1, -15, -4, 2, 3, 8, 3);
		var stabL = rig.bone("stab_l", "body").pivot(0, -1, 24).rotation(0, -30, 0);
		atlas.box(stabL, 0, -0.5F, -3, 13, 1, 6, 0);
		var stabR = rig.bone("stab_r", "body").pivot(0, -1, 24).rotation(0, 30, 0);
		atlas.box(stabR, -13, -0.5F, -3, 13, 1, 6, 0);
		for (int side = -1; side <= 1; side += 2) {
			String s = side < 0 ? "r" : "l";
			var engine = rig.bone("engine_" + s, "body").pivot(side * 14, 5, -4);
			atlas.box(engine, -3, -3, -8, 6, 6, 16, 9);
			atlas.box(engine, -3.4F, -3.4F, -8.5F, 6.8F, 6.8F, 2, 3);
			var fan = rig.bone("fan_" + s, "engine_" + s).pivot(0, 0, -8.6F);
			atlas.box(fan, -2.5F, -0.5F, 0, 5, 1, 0.5F, 15);
			atlas.box(fan, -0.5F, -2.5F, 0, 1, 5, 0.5F, 15);
			var flame = rig.bone("flame_" + s, "engine_" + s).pivot(0, 0, 8);
			atlas.box(flame, -2, -2, 0, 4, 4, 7, 12);
			var pylon = rig.bone("pylon_" + s, "body").pivot(side * 9, 2, -4);
			atlas.box(pylon, -4, -0.5F, -4, 8, 1, 8, 1);
			rig.rotate("fan_" + s, null, null, "ridden * (state.fuel > 0) * time * 1440 + time * 40")
					.scale("flame_" + s, "1", "1", "ridden * (state.fuel > 0) * (1 + 0.35 * sin(time * 2600))");
		}
		var gearF = rig.bone("gear_f", "body").pivot(0, 5, -20);
		atlas.box(gearF, -0.5F, 0, -0.5F, 1, 3, 1, 10);
		atlas.box(gearF, -1, 3, -1.5F, 2, 2, 3, 11);
		for (int side = -1; side <= 1; side += 2) {
			var gear = rig.bone("gear_" + (side < 0 ? "r" : "l"), "body").pivot(side * 4, 5, 4);
			atlas.box(gear, -0.5F, 0, -0.5F, 1, 3, 1, 10);
			atlas.box(gear, -1, 3, -1.5F, 2, 2, 3, 11);
			rig.rotate("gear_" + (side < 0 ? "r" : "l"), "(1 - on_ground) * -95", null, null);
		}
		rig.rotate("gear_f", "(1 - on_ground) * 95", null, null)
				.rotate("body", "clamp(-vertical_speed * 6, -20, 20)", null, null)
				.state("fuel");
		var skin = atlas.paint();
		return withEntityModel(base, "jet_v2", "Jet Bomber V2", GeneratedContentApi.rigModel(rig.build(), skin));
	}

	// ---------------------------------------------------------------- quadruped

	private static DynamicContentDefinition ram(DynamicContentDefinition base) throws Exception {
		Atlas atlas = new Atlas(List.of(
				"A7A49EFF", "86837DFF", "5F5C57FF",   // stone
				"6B8F3AFF", "557230FF", "3C5222FF",   // moss
				"E8DFC8FF", "C9BEA2FF", "9C9178FF",   // horn
				"2A2A2AFF", "FFB43AFF", "FFFFFFFF",
				"000000FF", "000000FF", "000000FF", "000000FF"));
		DynamicRigBuilder rig = new DynamicRigBuilder();
		var body = rig.bone("body", null).pivot(0, 10, 0);
		atlas.box(body, -6, -5, -10, 12, 10, 20, 0);
		atlas.box(body, -5, -7, -7, 10, 2, 13, 3);
		var head = rig.bone("head", "body").pivot(0, -2, -10);
		atlas.box(head, -3.5F, -4, -8, 7, 7, 8, 0);
		atlas.box(head, -2.5F, -1, -11, 5, 4, 3, 1);
		atlas.box(head, -3.6F, -2.5F, -7, 7.2F, 1, 1, 9);
		for (int side = -1; side <= 1; side += 2) {
			var horn = rig.bone("horn_" + (side < 0 ? "r" : "l"), "head").pivot(side * 3.5F, -3, -4).rotation(0, 0, side * 20);
			atlas.box(horn, side < 0 ? -4 : 0, -1.5F, -1.5F, 4, 3, 3, 6);
			var tip = rig.bone("horn_tip_" + (side < 0 ? "r" : "l"), "horn_" + (side < 0 ? "r" : "l"))
					.pivot(side * 4, 0, 0).rotation(-50, 0, 0);
			atlas.box(tip, side < 0 ? -2 : 0, -1, 0, 2, 2, 4, 6);
		}
		String[] legs = {"leg_fl", "leg_fr", "leg_bl", "leg_br"};
		float[][] pivots = {{4, 14, -7}, {-4, 14, -7}, {4, 14, 7}, {-4, 14, 7}};
		for (int index = 0; index < 4; index++) {
			var leg = rig.bone(legs[index], null).pivot(pivots[index][0], pivots[index][1], pivots[index][2]);
			atlas.box(leg, -2, 0, -2, 4, 10, 4, 0);
			atlas.box(leg, -2.2F, 7, -2.2F, 4.4F, 3, 4.4F, 1, 0);
			boolean phase = index == 0 || index == 3;
			rig.rotate(legs[index], "cos(walk * 38" + (phase ? "" : " + 180") + ") * 40 * walk_amount", null, null);
		}
		var tail = rig.bone("tail", "body").pivot(0, -3, 10).rotation(35, 0, 0);
		atlas.box(tail, -1, 0, 0, 2, 7, 2, 3);
		rig.rotate("head", "head_pitch", "head_yaw", null)
				.rotate("tail", null, null, "sin(time * 220) * 12")
				.move("body", null, "sin(time * 90) * 0.4 * idle", null);
		var skin = atlas.paint();
		return withEntityModel(base, "ram_v2", "Stone Ram V2", GeneratedContentApi.rigModel(rig.build(), skin));
	}

	// ---------------------------------------------------------------- block

	private static DynamicContentDefinition block(DynamicContentDefinition base) throws Exception {
		DynamicTextureSpec wood = solid(List.of("B8894FFF", "9C7040FF", "7A5530FF"), 16, 16, (x, y) -> y % 4 == 0 ? 2 : x % 7 == 3 ? 1 : 0);
		DynamicTextureSpec glass = solid(List.of("BFE8FF60", "E8F8FFC0", "7FB8D8A0"), 16, 16,
				(x, y) -> x == 0 || y == 0 || x == 15 || y == 15 ? 2 : (x + y) % 9 == 0 ? 1 : 0);
		var woodTexture = GeneratedContentApi.modelTexture("wood", wood);
		var glassTexture = GeneratedContentApi.modelTexture("glass", glass);
		var woodFaces = GeneratedContentApi.uniformFaces("wood");
		List<DynamicBlockModelElement> elements = new ArrayList<>();
		elements.add(new DynamicBlockModelElement(0, 0, 0, 16, 2, 16, true, woodFaces));
		elements.add(GeneratedContentApi.rotate(new DynamicBlockModelElement(1, 2, 7, 15, 4, 9, false, woodFaces),
				8, 3, 8, 0, 45, 0));
		elements.add(GeneratedContentApi.rotate(new DynamicBlockModelElement(1, 4, 7, 15, 6, 9, false, woodFaces),
				8, 5, 8, 0, -45, 0));
		elements.add(GeneratedContentApi.rotate(new DynamicBlockModelElement(7, 2, 7, 9, 16, 9, true, woodFaces),
				8, 2, 8, 22.5F, 0, 0));
		elements.add(GeneratedContentApi.rotate(new DynamicBlockModelElement(2, 6, 7.5F, 14, 14, 8.5F, false,
				GeneratedContentApi.fullFaces("glass")), 8, 10, 8, 0, 30, 15));
		DynamicBlockModel model = new DynamicBlockModel(List.of(woodTexture, glassTexture), "wood",
				GeneratedContentApi.uniformFaces("wood"), elements);
		return new DynamicContentDefinition(base.type(), "rotated_v2", "Rotated Display V2", base.description(),
				base.rarityTier(), base.textureSeed() + 1, woodTexture.hash(), wood, null, null, base.block(), null, null,
				base.behaviorSource(), model, base.customParticles(), null, null, null, DynamicItemVisuals.NONE, null, null);
	}

	// ---------------------------------------------------------------- armor

	private static DynamicContentDefinition jetpack(DynamicContentDefinition base) throws Exception {
		Atlas atlas = new Atlas(List.of(
				"B87333FF", "96592AFF", "6E4020FF",   // copper
				"4A4F58FF", "34383FFF", "22252AFF",   // dark metal
				"FFD25AC0", "FF8A2AA0", "FF5A1A80",   // flame
				"D0342CFF", "9E2620FF", "6E1A16FF",
				"F4F6F8FF", "C9CED6FF", "8C939EFF", "000000FF"));
		DynamicRigBuilder rig = new DynamicRigBuilder();
		var pack = rig.bone("pack", "body").pivot(0, 0, 2);
		atlas.box(pack, -4, 1, 0, 8, 9, 2, 3);
		for (int side = -1; side <= 1; side += 2) {
			String s = side < 0 ? "r" : "l";
			var tank = rig.bone("tank_" + s, "pack").pivot(side * 2.5F, 0, 3.5F);
			atlas.box(tank, -2, 0, -1.5F, 4, 11, 4, 0);
			atlas.box(tank, -1.5F, -1.5F, -1, 3, 1.5F, 3, 9);
			var nozzle = rig.bone("nozzle_" + s, "tank_" + s).pivot(0, 11, 0.5F);
			atlas.box(nozzle, -1.5F, 0, -1.5F, 3, 2, 3, 3);
			var flame = rig.bone("flame_" + s, "nozzle_" + s).pivot(0, 2, 0);
			atlas.box(flame, -1, 0, -1, 2, 6, 2, 6);
			var wing = rig.bone("wing_" + s, "pack").pivot(side * 4, 3, 1);
			atlas.box(wing, side < 0 ? -12 : 0, -0.5F, -0.5F, 12, 5, 1, 12);
			rig.scale("flame_" + s, "1", "(gliding || sneaking) * (1 + 0.4 * sin(time * 2600 + " + (side * 90) + "))", "1")
					.rotate("wing_" + s, null, side + " * (1 - gliding) * 75", null);
		}
		var skin = atlas.paint();
		DynamicArmorGeometry geometry = GeneratedContentApi.armorRig(rig.build(), skin);
		return new DynamicContentDefinition(base.type(), "jetpack_v2", "Jetpack V2", base.description(),
				base.rarityTier(), base.textureSeed() + 1, base.textureHash(), base.texture(),
				base.armorDisplayTextureHash(), base.armorDisplayTexture(), null, null, base.armor(),
				base.behaviorSource(), null, base.customParticles(), null, null, null, DynamicItemVisuals.NONE, null, geometry);
	}

	// ---------------------------------------------------------------- helpers

	private interface Pixel {
		int index(int x, int y);
	}

	private static DynamicTextureSpec solid(List<String> palette, int width, int height, Pixel pixel) {
		List<String> rows = new ArrayList<>();
		for (int y = 0; y < height; y++) {
			StringBuilder row = new StringBuilder();
			for (int x = 0; x < width; x++) row.append(KEYS.charAt(pixel.index(x, y)));
			rows.add(row.toString());
		}
		return new DynamicTextureSpec(palette, rows);
	}

	/**
	 * Packs every face of every box into one maximum-size skin at the largest uniform texel density that fits, then paints
	 * each face from its material's three shades (top light, sides mid, bottom dark, darker rim). Large models need
	 * explicit face UVs because a full-density box net would not fit in the skin.
	 */
	private static final class Atlas {
		private final List<String> palette;
		private final List<Pending> boxes = new ArrayList<>();

		Atlas(List<String> palette) {
			this.palette = palette;
		}

		void box(DynamicRigBuilder.Bone bone, float x, float y, float z, float w, float h, float d, int material) {
			box(bone, x, y, z, w, h, d, material, 0);
		}

		void box(DynamicRigBuilder.Bone bone, float x, float y, float z, float w, float h, float d, int material, float inflate) {
			Pending pending = new Pending(bone, x, y, z, w, h, d, material, inflate);
			boxes.add(pending);
		}

		DynamicTextureSpec paint() {
			int size = DynamicTextureSpec.MAX_DIMENSION;
			float scale = 1;
			Map<Pending, Map<DynamicRigFace, int[]>> layout = null;
			for (; scale > 0.05F; scale *= 0.85F) {
				layout = pack(scale, size);
				if (layout != null) break;
			}
			if (layout == null) throw new IllegalStateException("atlas does not fit");
			int[][] pixels = new int[size][size];
			for (int[] row : pixels) Arrays.fill(row, 11 % palette.size());
			for (Pending box : boxes) {
				Map<DynamicRigFace, int[]> faces = layout.get(box);
				for (var entry : faces.entrySet()) {
					int[] rect = entry.getValue();
					int shade = switch (entry.getKey()) {
						case TOP -> 0;
						case BOTTOM -> 2;
						default -> 1;
					};
					for (int py = rect[1]; py < rect[3]; py++) {
						for (int px = rect[0]; px < rect[2]; px++) {
							boolean rim = (rect[2] - rect[0] > 3 && (px == rect[0] || px == rect[2] - 1))
									|| (rect[3] - rect[1] > 3 && (py == rect[1] || py == rect[3] - 1));
							pixels[py][px] = Math.min(palette.size() - 1, box.material + Math.min(2, shade + (rim ? 1 : 0)));
						}
					}
				}
				box.bone.inflate(box.inflate);
				for (var entry : faces.entrySet()) {
					int[] rect = entry.getValue();
					box.bone.face(entry.getKey(), rect[0], rect[1], rect[2], rect[3]);
				}
				box.bone.texOffs(0, 0).addBox(box.x, box.y, box.z, box.w, box.h, box.d);
				box.bone.inflate(0);
			}
			List<String> rows = new ArrayList<>();
			for (int[] row : pixels) {
				StringBuilder text = new StringBuilder();
				for (int value : row) text.append(KEYS.charAt(value));
				rows.add(text.toString());
			}
			return new DynamicTextureSpec(palette, rows);
		}

		private Map<Pending, Map<DynamicRigFace, int[]>> pack(float scale, int size) {
			record Face(Pending box, DynamicRigFace face, int width, int height) { }
			List<Face> faces = new ArrayList<>();
			for (Pending box : boxes) {
				for (DynamicRigFace face : DynamicRigFace.values()) {
					float a = switch (face) { case TOP, BOTTOM, FRONT, BACK -> box.w; default -> box.d; };
					float b = switch (face) { case TOP, BOTTOM -> box.d; default -> box.h; };
					faces.add(new Face(box, face, Math.max(1, Math.round(a * scale)), Math.max(1, Math.round(b * scale))));
				}
			}
			faces.sort((left, right) -> Integer.compare(right.height, left.height));
			Map<Pending, Map<DynamicRigFace, int[]>> layout = new java.util.IdentityHashMap<>();
			int x = 0, y = 0, shelf = 0;
			for (Face face : faces) {
				if (face.width > size) return null;
				if (x + face.width > size) {
					x = 0;
					y += shelf;
					shelf = 0;
				}
				if (y + face.height > size) return null;
				layout.computeIfAbsent(face.box, ignored -> new EnumMap<>(DynamicRigFace.class))
						.put(face.face, new int[] {x, y, x + face.width, y + face.height});
				x += face.width;
				shelf = Math.max(shelf, face.height);
			}
			return layout;
		}

		private record Pending(DynamicRigBuilder.Bone bone, float x, float y, float z, float w, float h, float d,
				int material, float inflate) {
		}
	}

}
