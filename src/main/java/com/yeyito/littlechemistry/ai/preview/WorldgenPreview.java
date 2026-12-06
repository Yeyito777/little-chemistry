package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.VanillaBlockArt;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.worldgen.DynamicGrowthSpec;
import com.yeyito.littlechemistry.worldgen.TreeShape;
import com.yeyito.littlechemistry.worldgen.DynamicFruitSpec;
import com.yeyito.littlechemistry.worldgen.DynamicTreeSpec;
import com.yeyito.littlechemistry.worldgen.DynamicNaturalPlacement;
import com.yeyito.littlechemistry.worldgen.DynamicOreVein;
import com.yeyito.littlechemistry.worldgen.DynamicPlantPatch;
import com.yeyito.littlechemistry.worldgen.DynamicStructurePlacement;
import com.yeyito.littlechemistry.worldgen.DynamicStructureTemplate;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec;
import com.yeyito.littlechemistry.worldgen.NaturalArt;
import com.yeyito.littlechemistry.worldgen.NaturalPlantBlock;
import com.yeyito.littlechemistry.worldgen.WorldgenPlacer;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Previews of natural occurrence: an ore cross-section with measured blocks per chunk, a patch map, the growth stages,
 * and an isometric render of each structure template. The simulations use the generator's own vein walk and counts.
 */
public final class WorldgenPreview {
	private static final int VIEW_CELL = 320;
	private static final int ICON_CELL = 160;
	private static final int SIMULATED_CHUNKS = 64;
	private static final int STONE = 0xFF7D7D7D;
	private static final int DEEPSLATE = 0xFF4D4D55;
	private static final int SKY = 0xFF9DBCE8;
	private static final List<PreviewRenderer.View> STRUCTURE_VIEWS = List.of(
			new PreviewRenderer.View("north+east above", 45, 30), new PreviewRenderer.View("south+west above", 225, 30),
			new PreviewRenderer.View("from above", 45, 80), new PreviewRenderer.View("north", 0, 0));

	private WorldgenPreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		DynamicWorldgenSpec spec = content.worldgen();
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (spec == null) return sheets;
		DynamicBlockModel model = content.block() == null ? null : content.blockModel();
		if (!spec.ores().isEmpty() && model != null) {
			ores(spec, model).writePng(directory.resolve("worldgen-ores.png"));
			sheets.add(new ContentPreview.Sheet("worldgen-ores.png", "ore veins in a 128-block-wide vertical slice "
					+ "(8 chunks; every ore within 16 blocks of depth projected; stone grey, deepslate dark, sky above y 64), "
					+ "with blocks and veins per chunk measured over " + SIMULATED_CHUNKS + " simulated chunks, and the stone "
					+ "and deepslate faces of the natural ore"));
		}
		if (!spec.patches().isEmpty() && model != null) {
			patches(spec, content).writePng(directory.resolve("worldgen-patches.png"));
			sheets.add(new ContentPreview.Sheet("worldgen-patches.png", "each patch rule seen from above over 4x4 chunks "
					+ "of flat ground (chunk lines dark), with blocks per chunk measured over " + SIMULATED_CHUNKS + " chunks"));
		}
		if (spec.growth() != null && model != null) {
			growth(spec, model).writePng(directory.resolve("worldgen-growth.png"));
			sheets.add(new ContentPreview.Sheet("worldgen-growth.png", "growth stages seedling to mature as the world draws "
					+ "them (cut-out crossed planes on farmland), then each stage texture enlarged"));
		}
		if (spec.growth() != null && spec.growth().tree() != null) {
			tree(spec, content).writePng(directory.resolve("worldgen-tree.png"));
			sheets.add(new ContentPreview.Sheet("worldgen-tree.png", "the tree the mature plant grows into, as planned for "
					+ "one sapling (heights vary within the range) on a ground plate: trunk, its own leaves, bearing leaves "
					+ "drawn ripe; then the leaves at each fruit stage (bare, then ripening to ripe) enlarged"));
		}
		for (DynamicStructureTemplate structure : spec.structures()) {
			String file = "worldgen-structure-" + structure.id() + ".png";
			PreviewRenderer.sheet(structure(structure, content), STRUCTURE_VIEWS, VIEW_CELL, 2).writePng(directory.resolve(file));
			sheets.add(new ContentPreview.Sheet(file, String.format(Locale.ROOT, "structure %s (%dx%dx%d blocks, %s, one per "
					+ "%d chunks) unrotated on a ground plate; vanilla blocks drawn with their textures and collision "
					+ "shapes, generated blocks with their own art", structure.id(), structure.sizeX(), structure.sizeY(),
					structure.sizeZ(), structure.placement().name().toLowerCase(Locale.ROOT), structure.rarity())));
		}
		return sheets;
	}

	// ---- ores

	private static PreviewImage ores(DynamicWorldgenSpec spec, DynamicBlockModel model) {
		int[][] faces = NaturalArt.cube(model, spec);
		int oreColor = accent(faces[1]);
		int deepColor = accent(faces[3]);
		int top = 80;
		int bottom = -64;
		for (DynamicOreVein ore : spec.ores()) {
			top = Math.max(top, Math.min(320, ore.maxY() + 8));
			bottom = Math.min(bottom, ore.minY() - 8);
		}
		int scale = top - bottom > 220 ? 2 : 3;
		final int sliceTop = top;
		final int sliceBottom = bottom;
		int width = 128 * scale;
		int height = (top - bottom) * scale;
		PreviewImage slice = new PreviewImage(width + 60, height + 40, 0xFF303030);
		for (int y = bottom; y < top; y++) {
			int color = y >= 64 ? SKY : y < 0 ? DEEPSLATE : STONE;
			slice.fill(48, 30 + (top - 1 - y) * scale, width, scale, color);
		}
		List<String> lines = new ArrayList<>();
		for (int index = 0; index < spec.ores().size(); index++) {
			DynamicOreVein ore = spec.ores().get(index);
			long blocks = 0;
			long veins = 0;
			for (int chunk = 0; chunk < SIMULATED_CHUNKS; chunk++) {
				int chunkX = chunk % 8;
				int chunkZ = chunk / 8;
				RandomSource random = RandomSource.create(chunk * 341_873_128_712L + index * 0x9E3779B97F4A7C15L + 1);
				int count = WorldgenPlacer.count(ore.veinsPerChunk(), random);
				veins += count;
				for (int vein = 0; vein < count; vein++) {
					BlockPos center = new BlockPos(chunkX * 16 + random.nextInt(16), WorldgenPlacer.veinY(ore, random),
							chunkZ * 16 + random.nextInt(16));
					boolean drawn = chunkZ == 0;
					blocks += WorldgenPlacer.vein(center, ore.size(), random, position -> {
						if (!host(ore, position.getY())) return false;
						if (drawn && position.getX() >= 0 && position.getX() < 128 && position.getY() >= sliceBottom
								&& position.getY() < sliceTop) {
							slice.fill(48 + position.getX() * scale, 30 + (sliceTop - 1 - position.getY()) * scale, scale, scale,
									position.getY() < 0 ? deepColor : oreColor);
						}
						return true;
					});
				}
			}
			lines.add(String.format(Locale.ROOT, "rule %d: y %d to %d  size %d%s", index + 1, ore.minY(), ore.maxY(),
					ore.size(), ore.triangle() ? "  triangle" : ""));
			lines.add(String.format(Locale.ROOT, "  %.2f veins  %.1f blocks per chunk", veins / (double) SIMULATED_CHUNKS,
					blocks / (double) SIMULATED_CHUNKS));
		}
		for (int y = (int) Math.ceil(bottom / 32.0) * 32; y < top; y += 32) {
			slice.label("y" + y, 2, 30 + (top - 1 - y) * scale - 4);
			slice.fill(40, 30 + (top - 1 - y) * scale, 6, 1, 0xFFFFFFFF);
		}
		slice.label("vertical slice 128 blocks wide", 48, 8);
		int legendTop = slice.height() + 4;
		PreviewImage sheet = new PreviewImage(slice.width(), legendTop + 18 * lines.size() + 120, 0xFF303030);
		sheet.blit(slice, 0, 0);
		for (int line = 0; line < lines.size(); line++) sheet.label(lines.get(line), 6, legendTop + line * 18);
		int texturesTop = legendTop + 18 * lines.size() + 8;
		sheet.texture(new PreviewTexture("side", 16, 16, faces[1]), 6, texturesTop, 6, false);
		sheet.texture(new PreviewTexture("deep", 16, 16, faces[3]), 120, texturesTop, 6, false);
		sheet.label("stone", 6, texturesTop + 100);
		sheet.label("deepslate", 120, texturesTop + 100);
		return sheet;
	}

	/** Whether the simulated world holds a replaceable host block at y: stone and deepslate below the surface at 64. */
	private static boolean host(DynamicOreVein ore, int y) {
		boolean stoneHost = ore.replaces().equals(DynamicOreVein.STONE);
		return stoneHost ? y < 64 && y >= -64 : y >= ore.minY() - 8 && y <= ore.maxY() + 8;
	}

	// ---- patches

	private static PreviewImage patches(DynamicWorldgenSpec spec, GeneratedContentSpec content) {
		DynamicBlockModel model = content.blockModel();
		boolean plant = content.block().shape() == DynamicBlockShape.CROSS;
		int color = plant ? accent(NaturalArt.plant(model, spec)[NaturalPlantBlock.STAGES - 1])
				: accent(NaturalArt.cube(model, spec)[0]);
		List<PreviewImage> cells = new ArrayList<>();
		for (int index = 0; index < spec.patches().size(); index++) {
			DynamicPlantPatch patch = spec.patches().get(index);
			int scale = 4;
			PreviewImage map = new PreviewImage(64 * scale + 12, 64 * scale + 40, 0xFF303030);
			int ground = patch.placement() == DynamicNaturalPlacement.SURFACE ? 0xFF6B5A45
					: patch.placement() == DynamicNaturalPlacement.UNDERWATER ? 0xFF2E5C9A : STONE;
			map.fill(6, 34, 64 * scale, 64 * scale, ground);
			for (int line = 1; line < 4; line++) {
				map.fill(6 + line * 16 * scale, 34, 1, 64 * scale, 0xFF202020);
				map.fill(6, 34 + line * 16 * scale, 64 * scale, 1, 0xFF202020);
			}
			Set<Long> occupied = new HashSet<>();
			long placed = 0;
			for (int chunk = 0; chunk < SIMULATED_CHUNKS; chunk++) {
				int chunkX = chunk % 8;
				int chunkZ = chunk / 8;
				RandomSource random = RandomSource.create(chunk * 132_897_987_541L + index * 0x632BE59BD9B4E019L + 7);
				int count = WorldgenPlacer.count(patch.patchesPerChunk(), random);
				for (int one = 0; one < count; one++) {
					int x = chunkX * 16 + random.nextInt(16);
					int z = chunkZ * 16 + random.nextInt(16);
					for (int attempt = 0; attempt < patch.tries(); attempt++) {
						int px = x + (patch.spread() == 0 ? 0 : random.nextInt(patch.spread() * 2 + 1) - patch.spread());
						int pz = z + (patch.spread() == 0 ? 0 : random.nextInt(patch.spread() * 2 + 1) - patch.spread());
						if (!occupied.add((long) px << 32 | pz & 0xFFFFFFFFL)) continue;
						placed++;
						if (px >= 0 && px < 64 && pz >= 0 && pz < 64) map.fill(6 + px * scale, 34 + pz * scale, scale, scale, color);
					}
				}
			}
			map.label(String.format(Locale.ROOT, "%s %.1f per chunk", patch.placement().name().toLowerCase(Locale.ROOT)
					.replace('_', ' '), placed / (double) SIMULATED_CHUNKS), 6, 6);
			map.label("4x4 chunks from above on dirt", 6, 20);
			cells.add(map);
		}
		return PreviewImage.grid(cells, Math.min(2, cells.size()));
	}

	// ---- growth

	private static PreviewImage growth(DynamicWorldgenSpec spec, DynamicBlockModel model) {
		DynamicGrowthSpec growth = spec.growth();
		int[][] stages = NaturalArt.plant(model, spec);
		int count = growth.stages().size() + 1;
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		builder.texture(new PreviewTexture("soil", 16, 16, flat(0xFF6B4A2E)));
		for (int stage = 0; stage < count; stage++) {
			builder.texture(new PreviewTexture("stage" + stage, 16, 16, stages[stage]));
			float x = (count - 1 - stage) * 20;
			builder.quad(new float[] {x, 0, 0, x + 16, 0, 0, x + 16, 0, 16, x, 0, 16}, new float[] {0, 0, 16, 0, 16, 16, 0, 16},
					"soil", true);
			cross(builder, "stage" + stage, x, 0, 0);
		}
		PreviewImage render = PreviewRenderer.sheet(builder.build(),
				List.of(new PreviewRenderer.View("stages left to right", 20, 20)), Math.max(VIEW_CELL, count * 110), 1);
		List<PreviewImage> icons = new ArrayList<>();
		for (int stage = 0; stage < count; stage++) {
			PreviewImage icon = new PreviewImage(ICON_CELL, ICON_CELL, PreviewImage.BACKGROUND);
			icon.texture(new PreviewTexture("s", 16, 16, stages[stage]), 16, 24, 8, true);
			icon.label(stage == count - 1 ? "mature" : "stage " + stage, 6, 6);
			icons.add(icon);
		}
		PreviewImage strip = PreviewImage.grid(icons, Math.min(4, icons.size()));
		PreviewImage sheet = new PreviewImage(Math.max(render.width(), strip.width()), render.height() + strip.height() + 48,
				0xFF303030);
		sheet.blit(render, 0, 0);
		sheet.blit(strip, 0, render.height() + 4);
		int notes = render.height() + strip.height() + 10;
		sheet.label(String.format(Locale.ROOT, "%.1f min per stage  light %d+%s", growth.minutesPerStage(), growth.minLight(),
				growth.bonemeal() ? "  bone meal" : ""), 6, notes);
		if (growth.matureStructure() != null) sheet.label("grows into " + growth.matureStructure(), 6, notes + 18);
		return sheet;
	}

	private static PreviewImage tree(DynamicWorldgenSpec spec, GeneratedContentSpec content) {
		DynamicTreeSpec tree = spec.growth().tree();
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		Look trunk = tree.trunk().equals("self") ? null : look(builder, "L", tree.trunk(), content);
		int[][] leaves = NaturalArt.leaves(spec);
		builder.texture(new PreviewTexture("lv0", 16, 16, leaves[0]));
		builder.texture(new PreviewTexture("lv3", 16, 16, leaves[DynamicFruitSpec.RIPE]));
		List<AABB> cube = List.of(new AABB(0, 0, 0, 1, 1, 1));
		Look bare = new Look("lv0", "lv0", "lv0", cube, false, false);
		Look ripe = new Look("lv3", "lv3", "lv3", cube, false, false);
		RandomSource random = RandomSource.create(7L);
		List<TreeShape.Part> parts = TreeShape.plan(tree, random);
		int reach = TreeShape.bounds(parts)[2] + 1;
		builder.texture(new PreviewTexture("ground", 16, 16, flat(0xFF5E9E3A)));
		for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
			builder.quad(new float[] {x * 16, -0.05F, z * 16, x * 16 + 16, -0.05F, z * 16, x * 16 + 16, -0.05F, z * 16 + 16,
					x * 16, -0.05F, z * 16 + 16}, new float[] {0, 0, 16, 0, 16, 16, 0, 16}, "ground", true);
		}
		int bearing = 0, total = 0;
		for (TreeShape.Part part : parts) {
			Look look;
			if (part.log()) {
				look = trunk;
			} else {
				total++;
				boolean fruit = tree.fruit() != null && random.nextFloat() < tree.fruit().bearing();
				if (fruit) bearing++;
				look = fruit ? ripe : bare;
			}
			if (look == null) continue;
			float ox = part.x() * 16, oy = part.y() * 16, oz = part.z() * 16;
			if (look.cross()) {
				cross(builder, look.side(), ox, oy, oz);
				continue;
			}
			for (AABB box : look.boxes()) for (Direction direction : Direction.values()) face(builder, look, box, direction, ox, oy, oz);
		}
		PreviewImage render = PreviewRenderer.sheet(builder.build(), STRUCTURE_VIEWS.subList(0, 2), VIEW_CELL, 2);
		List<PreviewImage> icons = new ArrayList<>();
		String[] names = {"leaves", "fruit 1", "fruit 2", "ripe"};
		for (int stage = 0; stage < leaves.length; stage++) {
			if (stage > 0 && tree.fruit() == null) break;
			PreviewImage icon = new PreviewImage(ICON_CELL, ICON_CELL, PreviewImage.BACKGROUND);
			icon.texture(new PreviewTexture("s", 16, 16, leaves[stage]), 16, 24, 8, true);
			icon.label(names[stage], 6, 6);
			icons.add(icon);
		}
		PreviewImage strip = PreviewImage.grid(icons, Math.min(4, icons.size()));
		PreviewImage sheet = new PreviewImage(Math.max(render.width(), strip.width()), render.height() + strip.height() + 48,
				0xFF303030);
		sheet.blit(render, 0, 0);
		sheet.blit(strip, 0, render.height() + 4);
		int notes = render.height() + strip.height() + 10;
		sheet.label(String.format(Locale.ROOT, "trunk %s  height %d-%d  %s canopy r%d", tree.trunk(), tree.minHeight(),
				tree.maxHeight(), tree.canopy().serializedName(), tree.radius()), 6, notes);
		if (tree.fruit() != null) {
			DynamicFruitSpec fruit = tree.fruit();
			sheet.label(String.format(Locale.ROOT, "fruit %s x%d-%d  ~%.0f min to ripen  %d of %d leaves bear here",
					fruit.item(), fruit.minCount(), fruit.maxCount(), fruit.minutesToRipen(), bearing, total), 6, notes + 18);
		}
		return sheet;
	}

	private static void cross(PreviewMeshBuilder builder, String texture, float x, float y, float z) {
		float inset = 1.28F;
		float opposite = 16 - inset;
		builder.quad(new float[] {x + inset, y, z + inset, x + opposite, y, z + opposite, x + opposite, y + 16, z + opposite,
				x + inset, y + 16, z + inset}, new float[] {0, 16, 16, 16, 16, 0, 0, 0}, texture, false);
		builder.quad(new float[] {x + inset, y, z + opposite, x + opposite, y, z + inset, x + opposite, y + 16, z + inset,
				x + inset, y + 16, z + opposite}, new float[] {0, 16, 16, 16, 16, 0, 0, 0}, texture, false);
	}

	// ---- structures

	/** What one palette key draws: boxes with top/side/bottom textures, or crossed planes. */
	private record Look(String top, String side, String bottom, List<AABB> boxes, boolean cross, boolean full) {
	}

	private static PreviewMesh structure(DynamicStructureTemplate structure, GeneratedContentSpec content) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		Map<Character, Look> looks = new HashMap<>();
		structure.palette().forEach((key, value) -> {
			Look look = look(builder, key, value, content);
			if (look != null) looks.put(key.charAt(0), look);
		});
		int sx = structure.sizeX();
		int sy = structure.sizeY();
		int sz = structure.sizeZ();
		int below = structure.placement() == DynamicStructurePlacement.UNDERGROUND ? 0 : Math.min(structure.sink(), sy);
		builder.texture(new PreviewTexture("ground", 16, 16, flat(structure.placement() == DynamicStructurePlacement.UNDERWATER
				? 0xFFB8A878 : 0xFF5E9E3A)));
		float groundY = below * 16;
		for (int x = -1; x <= sx; x++) for (int z = -1; z <= sz; z++) {
			builder.quad(new float[] {x * 16, groundY - 0.05F, z * 16, x * 16 + 16, groundY - 0.05F, z * 16,
					x * 16 + 16, groundY - 0.05F, z * 16 + 16, x * 16, groundY - 0.05F, z * 16 + 16},
					new float[] {0, 0, 16, 0, 16, 16, 0, 16}, "ground", true);
		}
		for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
			char key = structure.key(x, y, z);
			Look look = key == 0 ? null : looks.get(key);
			if (look == null) continue;
			if (look.cross()) {
				cross(builder, look.side(), x * 16, y * 16, z * 16);
				continue;
			}
			for (AABB box : look.boxes()) {
				for (Direction direction : Direction.values()) {
					if (look.full() && hidden(structure, looks, x, y, z, direction)) continue;
					face(builder, look, box, direction, x * 16, y * 16, z * 16);
				}
			}
		}
		return builder.build();
	}

	private static boolean hidden(DynamicStructureTemplate structure, Map<Character, Look> looks, int x, int y, int z,
			Direction direction) {
		int nx = x + direction.getStepX();
		int ny = y + direction.getStepY();
		int nz = z + direction.getStepZ();
		if (nx < 0 || ny < 0 || nz < 0 || nx >= structure.sizeX() || ny >= structure.sizeY() || nz >= structure.sizeZ()) return false;
		char key = structure.key(nx, ny, nz);
		Look neighbour = key == 0 ? null : looks.get(key);
		return neighbour != null && neighbour.full();
	}

	private static void face(PreviewMeshBuilder builder, Look look, AABB box, Direction direction, float ox, float oy, float oz) {
		float x0 = (float) box.minX * 16, y0 = (float) box.minY * 16, z0 = (float) box.minZ * 16;
		float x1 = (float) box.maxX * 16, y1 = (float) box.maxY * 16, z1 = (float) box.maxZ * 16;
		float[] xyz;
		float[] uv;
		String texture = look.side();
		switch (direction) {
			case UP -> {
				xyz = new float[] {x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1};
				uv = new float[] {x0, z0, x1, z0, x1, z1, x0, z1};
				texture = look.top();
			}
			case DOWN -> {
				xyz = new float[] {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1};
				uv = new float[] {x0, z0, x1, z0, x1, z1, x0, z1};
				texture = look.bottom();
			}
			case NORTH -> {
				xyz = new float[] {x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0};
				uv = new float[] {16 - x0, 16 - y0, 16 - x1, 16 - y0, 16 - x1, 16 - y1, 16 - x0, 16 - y1};
			}
			case SOUTH -> {
				xyz = new float[] {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1};
				uv = new float[] {x0, 16 - y0, x1, 16 - y0, x1, 16 - y1, x0, 16 - y1};
			}
			case WEST -> {
				xyz = new float[] {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0};
				uv = new float[] {z0, 16 - y0, z1, 16 - y0, z1, 16 - y1, z0, 16 - y1};
			}
			default -> {
				xyz = new float[] {x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0};
				uv = new float[] {16 - z0, 16 - y0, 16 - z1, 16 - y0, 16 - z1, 16 - y1, 16 - z0, 16 - y1};
			}
		}
		for (int corner = 0; corner < 4; corner++) {
			xyz[corner * 3] += ox;
			xyz[corner * 3 + 1] += oy;
			xyz[corner * 3 + 2] += oz;
		}
		builder.quad(xyz, uv, texture, true);
	}

	private static @Nullable Look look(PreviewMeshBuilder builder, String key, String reference, GeneratedContentSpec content) {
		String prefix = "k" + (int) key.charAt(0);
		if (reference.equals("self")) {
			if (content.block() == null || content.blockModel() == null) return null;
			return generated(builder, prefix, content.block().shape(), content.blockModel(), content.worldgen());
		}
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = catalog(reference.substring("content:".length()));
			if (target == null || target.block() == null || target.blockModel() == null) return missing(builder, prefix);
			return generated(builder, prefix, target.block().shape(), target.blockModel(), target.worldgen());
		}
		BlockState state;
		try {
			state = WorldgenRefs.state(reference);
		} catch (RuntimeException invalid) {
			return missing(builder, prefix);
		}
		if (state.isAir()) return null;
		VanillaBlockArt.Art art = VanillaBlockArt.of(state);
		int fallback = 0xFF000000 | state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
		int[] side = art == null || art.side() == null ? flat(fallback) : art.side();
		int[] top = art == null || art.top() == null ? side : art.top();
		int[] bottom = art == null || art.bottom() == null ? side : art.bottom();
		builder.texture(new PreviewTexture(prefix + "t", 16, 16, top));
		builder.texture(new PreviewTexture(prefix + "s", 16, 16, side));
		builder.texture(new PreviewTexture(prefix + "b", 16, 16, bottom));
		if (art != null && art.cross()) return new Look(prefix + "t", prefix + "s", prefix + "b", List.of(), true, false);
		List<AABB> boxes = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
		if (boxes.isEmpty() && !state.getFluidState().isEmpty()) boxes = List.of(new AABB(0, 0, 0, 1, 0.875, 1));
		if (boxes.isEmpty()) boxes = List.of(new AABB(0.25, 0, 0.25, 0.75, 0.5, 0.75));
		boolean full = boxes.size() == 1 && boxes.getFirst().equals(new AABB(0, 0, 0, 1, 1, 1)) && state.canOcclude();
		return new Look(prefix + "t", prefix + "s", prefix + "b", boxes, false, full);
	}

	private static Look generated(PreviewMeshBuilder builder, String prefix, DynamicBlockShape shape, DynamicBlockModel model,
			@Nullable DynamicWorldgenSpec spec) {
		if (shape == DynamicBlockShape.CROSS || shape == DynamicBlockShape.STAR) {
			builder.texture(new PreviewTexture(prefix + "s", 16, 16, NaturalArt.plant(model, spec)[NaturalPlantBlock.STAGES - 1]));
			return new Look(prefix + "s", prefix + "s", prefix + "s", List.of(), true, false);
		}
		int[][] faces = NaturalArt.cube(model, spec);
		builder.texture(new PreviewTexture(prefix + "t", 16, 16, faces[0]));
		builder.texture(new PreviewTexture(prefix + "s", 16, 16, faces[1]));
		builder.texture(new PreviewTexture(prefix + "b", 16, 16, faces[2]));
		AABB box = switch (shape) {
			case SLAB -> new AABB(0, 0, 0, 1, 0.5, 1);
			case TORCH -> new AABB(7 / 16.0, 0, 7 / 16.0, 9 / 16.0, 10 / 16.0, 9 / 16.0);
			case FENCE -> new AABB(6 / 16.0, 0, 6 / 16.0, 10 / 16.0, 1, 10 / 16.0);
			default -> new AABB(0, 0, 0, 1, 1, 1);
		};
		return new Look(prefix + "t", prefix + "s", prefix + "b", List.of(box), false, shape == DynamicBlockShape.FULL_CUBE);
	}

	private static Look missing(PreviewMeshBuilder builder, String prefix) {
		int[] magenta = new int[256];
		for (int index = 0; index < 256; index++) magenta[index] = ((index / 16 + index) & 1) == 0 ? 0xFFF800F8 : 0xFF000000;
		builder.texture(new PreviewTexture(prefix + "s", 16, 16, magenta));
		return new Look(prefix + "s", prefix + "s", prefix + "s", List.of(new AABB(0, 0, 0, 1, 1, 1)), false, true);
	}

	private static @Nullable DynamicContentDefinition catalog(String name) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) return null;
		for (DynamicContentDefinition definition : manager.definitions()) if (definition.name().equals(name)) return definition;
		return null;
	}

	private static int[] flat(int argb) {
		int[] pixels = new int[256];
		for (int index = 0; index < pixels.length; index++) {
			int hash = index * 0x9E3779B1;
			hash ^= hash >>> 15;
			int delta = (hash & 15) - 8;
			int r = Math.clamp((argb >> 16 & 0xFF) + delta, 0, 255);
			int g = Math.clamp((argb >> 8 & 0xFF) + delta, 0, 255);
			int b = Math.clamp((argb & 0xFF) + delta, 0, 255);
			pixels[index] = 0xFF000000 | r << 16 | g << 8 | b;
		}
		return pixels;
	}

	/** Mean colour of a face's most saturated pixels: an ore's speckles rather than its stone. */
	private static int accent(int[] argb) {
		int[] chroma = new int[argb.length];
		int strongest = 0;
		for (int index = 0; index < argb.length; index++) {
			int pixel = argb[index];
			int r = pixel >> 16 & 0xFF, g = pixel >> 8 & 0xFF, b = pixel & 0xFF;
			chroma[index] = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
			strongest = Math.max(strongest, chroma[index]);
		}
		if (strongest < 24) return average(argb);
		long r = 0, g = 0, b = 0, n = 0;
		for (int index = 0; index < argb.length; index++) {
			if (chroma[index] * 10 < strongest * 6) continue;
			r += argb[index] >> 16 & 0xFF;
			g += argb[index] >> 8 & 0xFF;
			b += argb[index] & 0xFF;
			n++;
		}
		return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
	}

	/** Mean colour of the opaque pixels. */
	private static int average(int[] argb) {
		long r = 0, g = 0, b = 0, n = 0;
		for (int pixel : argb) {
			if (pixel >>> 24 < 128) continue;
			r += pixel >> 16 & 0xFF;
			g += pixel >> 8 & 0xFF;
			b += pixel & 0xFF;
			n++;
		}
		if (n == 0) return 0xFFFF00FF;
		return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
	}
}
