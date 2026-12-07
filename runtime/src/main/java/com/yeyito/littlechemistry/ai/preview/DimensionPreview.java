package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.dimension.DynamicDimensionSpec;
import com.yeyito.littlechemistry.dimension.DynamicDimensions;
import com.yeyito.littlechemistry.dimension.DynamicRealmBiome;
import com.yeyito.littlechemistry.dimension.DynamicRealmPortal;
import com.yeyito.littlechemistry.dimension.DynamicRealmSky;
import com.yeyito.littlechemistry.dimension.DynamicRealmTerrain;
import com.yeyito.littlechemistry.dimension.RealmBuilder;
import com.yeyito.littlechemistry.dimension.RealmBiomeSource;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Preview sheets of an invented dimension: a terrain cross-section (the real noise shape of its style, painted with its
 * blocks and biomes), each biome's sky, fog, water, plant, and cloud colours by day and night, and a top-down biome map
 * with the portal.
 */
public final class DimensionPreview {
	private static final long SEED = 0x5EEDL;
	private static final int WIDTH = 256;
	private static final int SCALE = 2;
	private static final int[] BIOME_MARKS = {0xFFE04848, 0xFF48A0E0, 0xFFE0C048, 0xFF58C058};

	private DimensionPreview() {
	}

	public static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		DynamicDimensionSpec spec = content.dimension();
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (spec == null) return sheets;
		Palette palette = new Palette(content);
		if (spec.terrain().generatedLevel()) {
			for (String[] sheet : com.yeyito.littlechemistry.levelgen.LevelVerification.preview(content, directory)) {
				sheets.add(new ContentPreview.Sheet(sheet[0] == null ? "level-map.png" : sheet[0], sheet[1]));
			}
		}
		PreviewImage terrain = spec.terrain().generatedLevel() ? null : terrain(spec, palette);
		if (terrain != null) {
			terrain.writePng(directory.resolve("dimension-terrain.png"));
			sheets.add(new ContentPreview.Sheet("dimension-terrain.png", "a " + WIDTH + "-block-wide vertical slice of the "
					+ "realm (y -64 at the bottom to 320 at the top, 2 px per block) from its terrain style's real noise: rock "
					+ "in the stone colour (deep rock below y 0), each floor's top and filler by biome, fluid below the sea "
					+ "level, the sky colour of the biome above; the strip over it marks which biome each column is in. Block "
					+ "colours are map colours (generated blocks: their texture's average)"));
		}
		skies(spec).writePng(directory.resolve("dimension-sky.png"));
		sheets.add(new ContentPreview.Sheet("dimension-sky.png", "each biome: the sky from zenith to horizon fog at noon "
				+ "and (with a day cycle) at night, the fog colour, water and underwater fog, grass and leaf tint, clouds, "
				+ "and its ambience; enclosed realms show the cave air instead of a sky"));
		if (spec.terrain().generatedLevel()) return sheets; // level-map.png is its map.
		map(spec, palette).writePng(directory.resolve("dimension-map.png"));
		sheets.add(new ContentPreview.Sheet("dimension-map.png", "top-down map of 1024x1024 blocks (4 blocks per pixel) "
				+ "coloured by biome top block with the biome marks of the terrain sheet, the share of each biome measured "
				+ "over it, and the portal (frame block around the tinted portal) if the realm has one"
				+ travelReport(spec)));
		sheets.addAll(AtmospherePreview.write(content, directory));
		return sheets;
	}

	/** The realm's arrival, rules, and links as read back from the spec, so the AI can check them. */
	private static String travelReport(DynamicDimensionSpec spec) {
		List<String> lines = com.yeyito.littlechemistry.dimension.RealmDescription.travel(spec);
		return lines.isEmpty() ? "" : ". Report:\n" + String.join("\n", lines);
	}

	// ---- terrain

	private static @Nullable PreviewImage terrain(DynamicDimensionSpec spec, Palette palette) {
		var server = DynamicDimensions.server();
		DynamicRealmTerrain terrain = spec.terrain();
		int height = RealmBuilder.HEIGHT;
		byte[][] shape;
		if (terrain.style().noise()) {
			if (server == null) return null; // Needs the noise registries of a running game.
			shape = RealmBuilder.shape(server.registryAccess(), terrain, SEED, 0, WIDTH);
		} else {
			shape = new byte[WIDTH][height];
			int y = 0;
			for (String layer : terrain.flatLayers()) {
				for (int count = 0; count < DynamicRealmTerrain.layerCount(layer) && y < height; count++, y++) {
					for (int column = 0; column < WIDTH; column++) shape[column][y] = 1;
				}
			}
		}
		if (shape == null) return null;
		int[] biomeOf = new int[WIDTH];
		for (int column = 0; column < WIDTH; column++) biomeOf[column] = RealmBiomeSource.index(spec, SEED, column >> 2, 0);
		int left = 36;
		int top = 14;
		PreviewImage image = new PreviewImage(left + WIDTH * SCALE + 8, top + height * SCALE + 8, 0xFF202020);
		int stone = palette.color(terrain.stone());
		int deep = terrain.deep() == null ? stone : palette.color(terrain.deep());
		int fluid = palette.fluid(terrain.fluid(), spec.biomes().getFirst());
		boolean noise = terrain.style().noise();
		for (int column = 0; column < WIDTH; column++) {
			DynamicRealmBiome biome = spec.biomes().get(biomeOf[column]);
			int air = spec.sky().skylight() ? 0xFF000000 | biome.skyColor() : 0xFF000000 | dim(biome.fogColor(), 0.35F);
			int topColor = palette.color(biome.top());
			int fillerColor = palette.color(biome.filler());
			int fillerLeft = 0;
			for (int y = height - 1; y >= 0; y--) {
				int code = shape[column][y];
				int color;
				if (code == 0) {
					color = air;
					fillerLeft = 0;
				} else if (code == 2) {
					color = fluid;
					fillerLeft = 0;
				} else {
					boolean floor = y + 1 >= height || shape[column][y + 1] != 1;
					int worldY = RealmBuilder.MIN_Y + y;
					if (noise && floor) {
						color = y + 1 < height && shape[column][y + 1] == 2 ? fillerColor : topColor;
						fillerLeft = 3;
					} else if (noise && fillerLeft > 0) {
						color = fillerColor;
						fillerLeft--;
					} else if (!noise) {
						color = flatLayerColor(terrain, palette, y);
					} else {
						color = worldY < 0 || (worldY < 8 && ((column * 7 + y * 13) % 8) >= worldY) ? deep : stone;
					}
					if (noise && terrain.bedrockFloor() && y == 0) color = 0xFF555555;
					if (noise && terrain.bedrockRoof() && worldY == highestRoof(terrain)) color = 0xFF555555;
				}
				image.fill(left + column * SCALE, top + (height - 1 - y) * SCALE, SCALE, SCALE, color);
			}
			image.fill(left + column * SCALE, top - 6, SCALE, 4, BIOME_MARKS[biomeOf[column] % BIOME_MARKS.length]);
		}
		int sea = terrain.effectiveSeaLevel();
		for (int y = -64; y <= 320; y += 64) {
			int row = top + (height - 1 - (y - RealmBuilder.MIN_Y)) * SCALE;
			if (row < top || row >= top + height * SCALE) continue;
			image.text(Integer.toString(y), 2, row - 3, 0xFFDDDDDD);
			image.fill(left - 4, row, 3, 1, 0xFFDDDDDD);
		}
		if (noise && !terrain.fluid().equals("minecraft:air")) {
			int row = top + (height - 1 - (sea - RealmBuilder.MIN_Y)) * SCALE;
			if (row >= top && row < top + height * SCALE) image.fill(left - 4, row, 3, 1, 0xFF60A0FF);
		}
		return image;
	}

	private static int highestRoof(DynamicRealmTerrain terrain) {
		return switch (terrain.style()) {
			case CAVES -> 127;
			case CAVERNS -> 127;
			default -> Integer.MIN_VALUE;
		};
	}

	private static int flatLayerColor(DynamicRealmTerrain terrain, Palette palette, int y) {
		int at = 0;
		for (String layer : terrain.flatLayers()) {
			at += DynamicRealmTerrain.layerCount(layer);
			if (y < at) return palette.color(DynamicRealmTerrain.layerBlock(layer));
		}
		return 0xFF000000;
	}

	// ---- skies

	private static PreviewImage skies(DynamicDimensionSpec spec) {
		List<PreviewImage> cells = new ArrayList<>();
		DynamicRealmSky sky = spec.sky();
		for (int index = 0; index < spec.biomes().size(); index++) {
			DynamicRealmBiome biome = spec.biomes().get(index);
			PreviewImage cell = new PreviewImage(300, 250, 0xFF202020);
			cell.fill(0, 0, 300, 6, BIOME_MARKS[index % BIOME_MARKS.length]);
			cell.text(biome.id() + " (weight " + biome.weight() + ")", 6, 10, 0xFFFFFFFF);
			if (sky.skylight()) {
				boolean cycle = sky.fixedTime() < 0;
				float fixedLight = cycle ? 1F : daylight(sky.fixedTime());
				gradient(cell, 6, 24, cycle ? 140 : 288, 90, scale(biome.skyColor(), fixedLight), scale(biome.fogColor(), fixedLight));
				cell.text(cycle ? "noon" : "fixed t=" + sky.fixedTime(), 10, 28, 0xFF000000);
				if (cycle) {
					gradient(cell, 154, 24, 140, 90, scale(biome.skyColor(), 0.12F), scale(biome.fogColor(), 0.12F));
					cell.text("night", 158, 28, 0xFFFFFFFF);
				}
				if ((biome.cloudColor() >>> 24) > 0) {
					int clouds = blend(biome.skyColor(), biome.cloudColor() & 0xFFFFFF, (biome.cloudColor() >>> 24) / 255F);
					cell.fill(30, 44, 70, 6, 0xFF000000 | clouds);
					cell.fill(60, 52, 50, 5, 0xFF000000 | clouds);
				}
			} else {
				gradient(cell, 6, 24, 288, 90, dim(biome.fogColor(), 0.3F + sky.ambientLight() * 0.5F), biome.fogColor());
				cell.text("enclosed: cave air, ambient light " + fmt(sky.ambientLight()), 10, 28, 0xFFFFFFFF);
			}
			int y = 122;
			y = swatch(cell, y, biome.fogColor(), "fog" + (biome.fogDistance() > 0 ? " " + (int) biome.fogDistance() + " blocks" : ""));
			y = swatch(cell, y, biome.waterColor(), "water");
			y = swatch(cell, y, biome.waterFogColor(), "underwater fog");
			y = swatch(cell, y, biome.grassColor() < 0 ? 0x7CBD6B : biome.grassColor(), "grass" + (biome.grassColor() < 0 ? " (vanilla)" : ""));
			y = swatch(cell, y, biome.foliageColor() < 0 ? 0x59AE30 : biome.foliageColor(), "leaves" + (biome.foliageColor() < 0 ? " (vanilla)" : ""));
			List<String> lines = new ArrayList<>();
			if (biome.particle() != null) lines.add("air: " + biome.particle() + " x" + fmt(biome.particleDensity()));
			if (biome.ambientLoop() != null) lines.add("loop: " + biome.ambientLoop());
			if (biome.music() != null) lines.add("music: " + biome.music());
			lines.add("temperature " + fmt(biome.temperature()) + (biome.precipitation() ? (biome.temperature() < 0.15F ? ", snow" : ", rain") : ", dry"));
			for (String line : lines) {
				cell.text(line, 6, y, 0xFFDDDDDD);
				y += 10;
			}
			cells.add(cell);
		}
		PreviewImage grid = PreviewImage.grid(cells, 2);
		PreviewImage sheet = new PreviewImage(grid.width(), grid.height() + 24, 0xFF202020);
		sheet.blit(grid, 0, 24);
		sheet.text(String.format(Locale.ROOT, "%s, %s, gravity x%s%s", sky.skylight() ? "open sky (" + sky.skybox().serialized() + ")"
				: "enclosed", sky.fixedTime() >= 0 ? "time fixed at " + sky.fixedTime() : "day " + fmt(sky.dayMinutes()) + " min",
				fmt(spec.gravity()), spec.mobs().isEmpty() ? "" : ", " + spec.mobs().size() + " spawning mobs"), 6, 8, 0xFFFFFFFF);
		return sheet;
	}

	private static int swatch(PreviewImage image, int y, int rgb, String label) {
		image.fill(6, y, 18, 8, 0xFF000000 | rgb);
		image.text(label + " #" + String.format(Locale.ROOT, "%06x", rgb & 0xFFFFFF), 30, y, 0xFFDDDDDD);
		return y + 11;
	}

	private static void gradient(PreviewImage image, int x, int y, int w, int h, int top, int bottom) {
		for (int row = 0; row < h; row++) image.fill(x, y + row, w, 1, 0xFF000000 | blend(top, bottom, row / (float) (h - 1)));
	}

	/** Rough vanilla sky brightness at a time of day (noon 6000 = 1, midnight 18000 = dark). */
	private static float daylight(int time) {
		double angle = ((time - 6000) / 24000.0) * Math.PI * 2;
		return (float) Math.max(0.12, Math.min(1, Math.cos(angle) * 2 + 0.5));
	}

	// ---- map

	private static PreviewImage map(DynamicDimensionSpec spec, Palette palette) {
		int size = 256;
		PreviewImage image = new PreviewImage(size + 200, size + 16, 0xFF202020);
		int[] counts = new int[spec.biomes().size()];
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				int biome = RealmBiomeSource.index(spec, SEED, x, z);
				counts[biome]++;
				int top = palette.color(spec.terrain().style().noise() ? spec.biomes().get(biome).top()
						: DynamicRealmTerrain.layerBlock(spec.terrain().flatLayers().getLast()));
				boolean edge = x > 0 && z > 0 && (RealmBiomeSource.index(spec, SEED, x - 1, z) != biome
						|| RealmBiomeSource.index(spec, SEED, x, z - 1) != biome);
				image.fill(8 + x, 8 + z, 1, 1, edge ? BIOME_MARKS[biome % BIOME_MARKS.length] : top);
			}
		}
		int y = 10;
		for (int index = 0; index < counts.length; index++) {
			image.fill(size + 16, y, 10, 8, BIOME_MARKS[index % BIOME_MARKS.length]);
			image.text(String.format(Locale.ROOT, "%s %d%%", spec.biomes().get(index).id(),
					Math.round(100F * counts[index] / (size * size))), size + 30, y, 0xFFFFFFFF);
			y += 12;
		}
		DynamicRealmPortal portal = spec.portal();
		if (portal != null) {
			y += 10;
			image.text("portal", size + 16, y, 0xFFFFFFFF);
			y += 12;
			int frame = palette.color(portal.frame());
			for (int column = 0; column < 4; column++) {
				for (int row = 0; row < 5; row++) {
					boolean edge = column == 0 || column == 3 || row == 0 || row == 4;
					image.fill(size + 16 + column * 14, y + row * 14, 14, 14, edge ? frame
							: 0xFF000000 | blend(portal.color(), 0x202020, 0.3F));
				}
			}
			y += 76;
			image.text("light with " + portal.activation(), size + 16, y, 0xFFDDDDDD);
			image.text("frame " + portal.frame(), size + 16, y + 10, 0xFFDDDDDD);
		}
		return image;
	}

	// ---- colours

	/** Colours of block references: vanilla map colours, generated blocks' texture averages. */
	private static final class Palette {
		private final GeneratedContentSpec content;
		private final Map<String, Integer> cache = new HashMap<>();
		private final Map<String, DynamicContentDefinition> catalog = new HashMap<>();

		Palette(GeneratedContentSpec content) {
			this.content = content;
			DynamicContentManager manager = DynamicContentManager.active();
			if (manager != null) for (DynamicContentDefinition definition : manager.definitions()) catalog.put(definition.name(), definition);
		}

		int color(String reference) {
			return cache.computeIfAbsent(reference, this::resolve);
		}

		int fluid(String reference, DynamicRealmBiome biome) {
			if (reference.equals("minecraft:water")) return 0xFF000000 | dim(biome.waterColor(), 0.85F);
			if (reference.equals("minecraft:lava")) return 0xFFD4600E;
			if (reference.equals("minecraft:air")) return 0xFF000000;
			return color(reference);
		}

		private int resolve(String reference) {
			try {
				if (reference.equals("self")) return average(content.texture());
				if (reference.startsWith("content:")) {
					DynamicContentDefinition target = catalog.get(reference.substring("content:".length()));
					return target == null ? 0xFFFF00FF : average(target.texture());
				}
				BlockState state = WorldgenRefs.state(reference);
				if (!state.getFluidState().isEmpty() && state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return 0xFFD4600E;
				int color = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
				return 0xFF000000 | (color == 0 ? 0x808080 : color);
			} catch (RuntimeException unresolved) {
				return 0xFFFF00FF;
			}
		}

		private static int average(@Nullable DynamicTextureSpec texture) {
			if (texture == null) return 0xFF808080;
			long r = 0, g = 0, b = 0, n = 0;
			for (int pixel : texture.argb()) {
				if ((pixel >>> 24) < 128) continue;
				r += pixel >> 16 & 0xFF;
				g += pixel >> 8 & 0xFF;
				b += pixel & 0xFF;
				n++;
			}
			return n == 0 ? 0xFF808080 : 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
		}
	}

	private static int blend(int from, int to, float t) {
		int r = (int) (((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
		int g = (int) (((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
		int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
		return r << 16 | g << 8 | b;
	}

	private static int dim(int rgb, float factor) {
		return blend(0, rgb, Math.max(0, Math.min(1, factor)));
	}

	private static int scale(int rgb, float factor) {
		return dim(rgb, factor);
	}

	private static String fmt(float value) {
		return value == Math.round(value) ? Integer.toString(Math.round(value)) : String.format(Locale.ROOT, "%.3g", value);
	}
}
