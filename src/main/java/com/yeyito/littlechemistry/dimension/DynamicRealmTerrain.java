package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A realm's land: a {@link DynamicTerrainStyle} built from vanilla noise with the realm's own blocks.
 *
 * <p>Blocks are {@code minecraft:...} ids (optionally with state, {@code minecraft:basalt[axis=y]}), {@code self}
 * (this content, if it is a full-cube block with a natural form) or {@code content:<name>} (another generated full-cube
 * block with a natural form, or for the fluid a generated fluid's bucket item).</p>
 *
 * @param style        terrain shape
 * @param stone        the bulk rock of the land (vanilla stone)
 * @param fluid        what fills seas, lakes, and aquifers below {@code seaLevel} (minecraft:water, minecraft:lava,
 *                     minecraft:air for none, or a generated fluid {@code content:<bucket name>})
 * @param seaLevel     fluid surface height (-64..300); {@link Integer#MIN_VALUE} = the style's default
 * @param deep         rock below y 0 (vanilla deepslate), or null for none
 * @param bedrockFloor bedrock at the bottom of the land
 * @param bedrockRoof  bedrock at the top of an enclosed land (CAVES, CAVERNS)
 * @param flatLayers   FLAT only: layers bottom to top, each {@code block} or {@code block*count} (at most 16 entries,
 *                     at most 64 blocks thick)
 * @param generator    GENERATED only: simple name of the behavior source's class implementing
 *                     {@link com.yeyito.littlechemistry.levelgen.LevelGenerator} (a nested class of GeneratedBehaviorImpl,
 *                     another top-level class of that file, or a helper class)
 * @param levelMinY    GENERATED only: lowest y of the level (a multiple of 16); other styles use {@link #VANILLA_MIN_Y}
 * @param levelHeight  GENERATED only: height of the level in blocks (a multiple of 16, 16-4064)
 */
public record DynamicRealmTerrain(DynamicTerrainStyle style, String stone, String fluid, int seaLevel, @Nullable String deep,
		boolean bedrockFloor, boolean bedrockRoof, List<String> flatLayers, @Nullable String generator, int levelMinY,
		int levelHeight) {
	public static final int DEFAULT_SEA_LEVEL = Integer.MIN_VALUE;
	public static final int VANILLA_MIN_Y = -64;
	public static final int VANILLA_HEIGHT = 384;

	/** Every style but GENERATED. */
	public DynamicRealmTerrain(DynamicTerrainStyle style, String stone, String fluid, int seaLevel, @Nullable String deep,
			boolean bedrockFloor, boolean bedrockRoof, List<String> flatLayers) {
		this(style, stone, fluid, seaLevel, deep, bedrockFloor, bedrockRoof, flatLayers, null, VANILLA_MIN_Y, VANILLA_HEIGHT);
	}

	public DynamicRealmTerrain {
		if (style == null) {
			ValidationProblems.report("A realm terrain needs a style");
			style = DynamicTerrainStyle.NORMAL;
		}
		stone = RealmText.block(stone == null ? "minecraft:stone" : stone, "terrain stone");
		fluid = RealmText.block(fluid == null ? "minecraft:water" : fluid, "terrain fluid");
		if (deep != null) deep = RealmText.block(deep, "terrain deep rock");
		if (seaLevel != DEFAULT_SEA_LEVEL && (seaLevel < -64 || seaLevel > 300)) {
			ValidationProblems.report("Realm sea level must be -64..300");
		}
		List<String> layers = new ArrayList<>();
		int thickness = 0;
		for (String raw : flatLayers == null ? List.<String>of() : flatLayers) {
			if (raw == null || raw.isBlank()) continue;
			String value = raw.strip();
			int count = 1;
			int star = value.lastIndexOf('*');
			if (star > 0 && value.substring(star + 1).matches("\\d{1,3}")) {
				count = Integer.parseInt(value.substring(star + 1));
				value = value.substring(0, star);
			}
			if (count < 1) ValidationProblems.report("A flat layer needs at least one block: " + raw);
			thickness += count;
			String block = RealmText.block(value, "flat layer");
			layers.add(count == 1 ? block : block + "*" + count);
		}
		flatLayers = List.copyOf(layers);
		if (flatLayers.size() > 16) ValidationProblems.report("At most 16 flat layers");
		if (thickness > 64) ValidationProblems.report("Flat layers are at most 64 blocks thick in total");
		if (style == DynamicTerrainStyle.FLAT && flatLayers.isEmpty()) ValidationProblems.report("FLAT terrain needs flatLayers");
		if (style != DynamicTerrainStyle.FLAT && !flatLayers.isEmpty()) ValidationProblems.report("flatLayers apply to FLAT terrain only");
		if (style == DynamicTerrainStyle.GENERATED) {
			if (generator == null || !generator.strip().matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
				ValidationProblems.report("GENERATED terrain names its LevelGenerator class by simple name, e.g. "
						+ "DynamicRealmTerrain.generated(\"OfficeMaze\")");
			} else {
				generator = generator.strip();
			}
			if (Math.floorMod(levelMinY, 16) != 0 || Math.floorMod(levelHeight, 16) != 0) {
				ValidationProblems.report("A generated level's minY and height must be multiples of 16 (withHeight)");
			}
			if (levelHeight < 16 || levelHeight > 4064 || levelMinY < -2032 || levelMinY + levelHeight > 2032) {
				ValidationProblems.report("A generated level spans 16-4064 blocks within y -2032..2031 (withHeight)");
			}
		} else {
			if (generator != null) ValidationProblems.report("A level generator applies to GENERATED terrain only");
			generator = null;
			levelMinY = VANILLA_MIN_Y;
			levelHeight = VANILLA_HEIGHT;
		}
	}

	/**
	 * Terrain whose every chunk comes from the content's own {@code LevelGenerator} class (by simple name), y 0..63
	 * until {@link #withHeight}. See {@code levelgen.md}.
	 */
	public static DynamicRealmTerrain generated(String generatorClass) {
		return new DynamicRealmTerrain(DynamicTerrainStyle.GENERATED, "minecraft:stone", "minecraft:air", DEFAULT_SEA_LEVEL,
				null, false, false, List.of(), generatorClass, 0, 64);
	}

	/** GENERATED only: the level's vertical range, {@code minY} and {@code height} multiples of 16. */
	public DynamicRealmTerrain withHeight(int minY, int height) {
		return new DynamicRealmTerrain(style, stone, fluid, seaLevel, deep, bedrockFloor, bedrockRoof, flatLayers, generator,
				minY, height);
	}

	/** Lowest y of the realm (the dimension type's min_y). */
	public int minY() {
		return levelMinY;
	}

	/** Height of the realm in blocks (the dimension type's height). */
	public int height() {
		return levelHeight;
	}

	public boolean generatedLevel() {
		return style == DynamicTerrainStyle.GENERATED;
	}

	public static DynamicRealmTerrain of(DynamicTerrainStyle style) {
		boolean enclosed = style.enclosed();
		return new DynamicRealmTerrain(style, "minecraft:stone", style == DynamicTerrainStyle.CAVERNS ? "minecraft:lava"
				: "minecraft:water", DEFAULT_SEA_LEVEL, null, style.noise() && style != DynamicTerrainStyle.FLOATING_ISLANDS
				&& style != DynamicTerrainStyle.VOID_ISLANDS, enclosed, List.of());
	}

	public static DynamicRealmTerrain normal() { return of(DynamicTerrainStyle.NORMAL); }
	public static DynamicRealmTerrain amplified() { return of(DynamicTerrainStyle.AMPLIFIED); }
	public static DynamicRealmTerrain floatingIslands() { return of(DynamicTerrainStyle.FLOATING_ISLANDS); }
	public static DynamicRealmTerrain caves() { return of(DynamicTerrainStyle.CAVES); }
	public static DynamicRealmTerrain caverns() { return of(DynamicTerrainStyle.CAVERNS); }
	public static DynamicRealmTerrain ocean() { return of(DynamicTerrainStyle.OCEAN); }
	public static DynamicRealmTerrain voidIslands() { return of(DynamicTerrainStyle.VOID_ISLANDS); }
	public static DynamicRealmTerrain voidWorld() { return of(DynamicTerrainStyle.VOID); }

	/** Superflat layers bottom to top, each {@code block} or {@code block*count}. */
	public static DynamicRealmTerrain flat(String... layers) {
		return new DynamicRealmTerrain(DynamicTerrainStyle.FLAT, "minecraft:stone", "minecraft:air", DEFAULT_SEA_LEVEL, null,
				false, false, List.of(layers));
	}

	public DynamicRealmTerrain withStone(String value) {
		return new DynamicRealmTerrain(style, value, fluid, seaLevel, deep, bedrockFloor, bedrockRoof, flatLayers, generator, levelMinY, levelHeight);
	}

	public DynamicRealmTerrain withFluid(String value) {
		return new DynamicRealmTerrain(style, stone, value, seaLevel, deep, bedrockFloor, bedrockRoof, flatLayers, generator, levelMinY, levelHeight);
	}

	public DynamicRealmTerrain withSeaLevel(int value) {
		return new DynamicRealmTerrain(style, stone, fluid, value, deep, bedrockFloor, bedrockRoof, flatLayers, generator, levelMinY, levelHeight);
	}

	public DynamicRealmTerrain withDeep(String value) {
		return new DynamicRealmTerrain(style, stone, fluid, seaLevel, value, bedrockFloor, bedrockRoof, flatLayers, generator, levelMinY, levelHeight);
	}

	public DynamicRealmTerrain withBedrock(boolean floor, boolean roof) {
		return new DynamicRealmTerrain(style, stone, fluid, seaLevel, deep, floor, roof, flatLayers, generator, levelMinY, levelHeight);
	}

	/** The sea level used: the given one, else the style's. */
	public int effectiveSeaLevel() {
		return seaLevel == DEFAULT_SEA_LEVEL ? style.defaultSeaLevel() : seaLevel;
	}

	/** Every block reference the terrain names (for verify and natural-form checks). */
	public List<String> blockReferences() {
		List<String> result = new ArrayList<>();
		if (style.noise()) result.add(stone);
		if (style.noise() && !fluid.equals("minecraft:air")) result.add(fluid);
		if (deep != null && style.noise()) result.add(deep);
		for (String layer : flatLayers) result.add(layerBlock(layer));
		return result;
	}

	public static String layerBlock(String layer) {
		int star = layer.lastIndexOf('*');
		return star > 0 && layer.substring(star + 1).matches("\\d{1,3}") ? layer.substring(0, star) : layer;
	}

	public static int layerCount(String layer) {
		int star = layer.lastIndexOf('*');
		return star > 0 && layer.substring(star + 1).matches("\\d{1,3}") ? Integer.parseInt(layer.substring(star + 1)) : 1;
	}
}
