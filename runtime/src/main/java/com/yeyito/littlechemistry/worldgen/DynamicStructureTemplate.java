package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small hand-authored structure: a palette of one-character keys and horizontal layers from the bottom up. In a
 * layer, each string is one row from north to south and each character one block from west to east. {@code .} and
 * space keep whatever the world has there; every other character must be a palette key.
 *
 * <p>Palette values: a block id with optional state ({@code minecraft:oak_stairs[facing=east]},
 * {@code minecraft:air} to carve), {@code self} (this definition's block), or {@code content:<name>} (another generated
 * block). Containers (chests, barrels) are filled from {@code loot}. The whole template rotates randomly unless
 * {@code rotate} is false; directional states rotate with it.</p>
 *
 * @param id          name used by growth ({@code growsInto}) and in previews ({@code [a-z0-9_]})
 * @param palette     key (one character) to block
 * @param layers      bottom to top; at most 15 x 16 x 15 (x, y, z) and 1024 non-kept cells
 * @param loot        what each container rolls (up to 12 entries)
 * @param placement   SURFACE (on the ground), BURIED (sunk {@code sink} blocks), UNDERGROUND (inside solid rock between
 *                    minY and maxY), UNDERWATER (on the bottom of water)
 * @param rarity      one structure per this many chunks on average (8-100000)
 * @param minY        lowest base y
 * @param maxY        highest base y
 * @param maxSlope    largest ground height difference under the footprint it accepts (0-8; surface/underwater)
 * @param sink        blocks the bottom layer sits below the ground surface (0-15; 1 hides the floor's edge)
 * @param foundation  block filled under the bottom layer down to the ground on slopes (e.g. minecraft:cobblestone), or null
 * @param rotate      random 90-degree rotation
 * @param where       dimensions and biomes
 */
public record DynamicStructureTemplate(String id, Map<String, String> palette, List<List<String>> layers,
		List<DynamicStructureLoot> loot, DynamicStructurePlacement placement, int rarity, int minY, int maxY, int maxSlope,
		int sink, @Nullable String foundation, boolean rotate, DynamicBiomeFilter where) {
	public static final int MAX_X = 15;
	public static final int MAX_Y = 16;
	public static final int MAX_Z = 15;
	public static final int MAX_CELLS = 1024;
	public static final int MAX_PALETTE = 24;
	public static final int MAX_CONTAINERS = 4;

	public DynamicStructureTemplate {
		if (id == null || !id.matches("[a-z0-9_]{1,32}")) {
			ValidationProblems.report("Structure id must match [a-z0-9_]{1,32}");
			id = "structure";
		}
		Map<String, String> normalizedPalette = new LinkedHashMap<>();
		if (palette != null) {
			palette.forEach((key, value) -> {
				if (key == null || key.length() != 1 || key.equals(".") || key.equals(" ")) {
					ValidationProblems.report("Structure palette keys are single characters other than '.' and space: " + key);
					return;
				}
				normalizedPalette.put(key, DynamicWorldgenText.contentRef(value, "palette '" + key + "'"));
			});
		}
		palette = java.util.Collections.unmodifiableMap(normalizedPalette);
		if (palette.isEmpty() || palette.size() > MAX_PALETTE) ValidationProblems.report("A structure palette has 1-" + MAX_PALETTE + " keys");
		List<List<String>> copiedLayers = new ArrayList<>();
		if (layers != null) for (List<String> layer : layers) copiedLayers.add(List.copyOf(layer));
		layers = List.copyOf(copiedLayers);
		loot = List.copyOf(loot == null ? List.of() : loot);
		if (loot.size() > 12) ValidationProblems.report("A structure has at most 12 loot entries");
		if (placement == null) placement = DynamicStructurePlacement.SURFACE;
		where = where == null ? DynamicBiomeFilter.overworld() : where;
		if (foundation != null && foundation.isBlank()) foundation = null;
		if (foundation != null) foundation = DynamicWorldgenText.contentRef(foundation, "foundation");
		if (rarity < 8 || rarity > 100_000) ValidationProblems.report("Structure rarity (one per N chunks) must be 8-100000");
		if (minY < -64 || maxY > 320 || minY >= maxY) ValidationProblems.report("Structure minY..maxY must lie in -64..320 with minY < maxY");
		if (maxSlope < 0 || maxSlope > 8) ValidationProblems.report("Structure maxSlope must be 0-8");
		if (sink < 0 || sink > 15) ValidationProblems.report("Structure sink must be 0-15");
		validateShape(palette, layers);
	}

	private static void validateShape(Map<String, String> palette, List<List<String>> layers) {
		if (layers.isEmpty() || layers.size() > MAX_Y) {
			ValidationProblems.report("A structure has 1-" + MAX_Y + " layers");
			return;
		}
		int depth = layers.getFirst().size();
		int width = depth == 0 ? 0 : layers.getFirst().getFirst().length();
		if (depth < 1 || depth > MAX_Z || width < 1 || width > MAX_X) {
			ValidationProblems.report("Structure layers are 1-" + MAX_Z + " rows of 1-" + MAX_X + " characters");
			return;
		}
		int cells = 0;
		java.util.Set<Character> unknown = new java.util.TreeSet<>();
		for (int y = 0; y < layers.size(); y++) {
			List<String> layer = layers.get(y);
			if (layer.size() != depth) {
				ValidationProblems.report("Structure layer " + y + " has " + layer.size() + " rows; layer 0 has " + depth);
				continue;
			}
			for (String row : layer) {
				if (row.length() != width) {
					ValidationProblems.report("Structure layer " + y + " has a row of " + row.length() + " characters; rows are "
							+ width + " wide");
					continue;
				}
				for (int x = 0; x < row.length(); x++) {
					char key = row.charAt(x);
					if (key == '.' || key == ' ') continue;
					cells++;
					if (!palette.containsKey(String.valueOf(key))) unknown.add(key);
				}
			}
		}
		if (!unknown.isEmpty()) ValidationProblems.report("Structure layers use keys missing from the palette: " + unknown);
		if (cells > MAX_CELLS) ValidationProblems.report("A structure places at most " + MAX_CELLS + " blocks; this one places " + cells);
		if (cells == 0) ValidationProblems.report("A structure must place at least one block");
	}

	/** On the ground surface, one per {@code rarity} chunks. */
	public static DynamicStructureTemplate surface(String id, Map<String, String> palette, List<List<String>> layers, int rarity) {
		return new DynamicStructureTemplate(id, palette, layers, List.of(), DynamicStructurePlacement.SURFACE, rarity, -64, 320,
				2, 0, null, true, DynamicBiomeFilter.overworld());
	}

	/** Enclosed in rock between minY and maxY. */
	public static DynamicStructureTemplate underground(String id, Map<String, String> palette, List<List<String>> layers,
			int rarity, int minY, int maxY) {
		return new DynamicStructureTemplate(id, palette, layers, List.of(), DynamicStructurePlacement.UNDERGROUND, rarity, minY,
				maxY, 8, 0, null, true, DynamicBiomeFilter.overworld());
	}

	/** On the bottom of oceans, rivers, and lakes. */
	public static DynamicStructureTemplate underwater(String id, Map<String, String> palette, List<List<String>> layers, int rarity) {
		return new DynamicStructureTemplate(id, palette, layers, List.of(), DynamicStructurePlacement.UNDERWATER, rarity, -64,
				320, 3, 0, null, true, DynamicBiomeFilter.overworld());
	}

	public DynamicStructureTemplate withLoot(DynamicStructureLoot... value) {
		return new DynamicStructureTemplate(id, palette, layers, List.of(value), placement, rarity, minY, maxY, maxSlope, sink,
				foundation, rotate, where);
	}

	/** Sunk this many blocks into the ground (BURIED when deeper than 0). */
	public DynamicStructureTemplate withSink(int value) {
		return new DynamicStructureTemplate(id, palette, layers, loot, placement == DynamicStructurePlacement.SURFACE && value > 0
				? DynamicStructurePlacement.BURIED : placement, rarity, minY, maxY, maxSlope, value, foundation, rotate, where);
	}

	public DynamicStructureTemplate withSlope(int value) {
		return new DynamicStructureTemplate(id, palette, layers, loot, placement, rarity, minY, maxY, value, sink, foundation,
				rotate, where);
	}

	public DynamicStructureTemplate withFoundation(String value) {
		return new DynamicStructureTemplate(id, palette, layers, loot, placement, rarity, minY, maxY, maxSlope, sink, value,
				rotate, where);
	}

	public DynamicStructureTemplate withHeight(int min, int max) {
		return new DynamicStructureTemplate(id, palette, layers, loot, placement, rarity, min, max, maxSlope, sink, foundation,
				rotate, where);
	}

	public DynamicStructureTemplate withoutRotation() {
		return new DynamicStructureTemplate(id, palette, layers, loot, placement, rarity, minY, maxY, maxSlope, sink, foundation,
				false, where);
	}

	public DynamicStructureTemplate withBiomes(DynamicBiomeFilter value) {
		return new DynamicStructureTemplate(id, palette, layers, loot, placement, rarity, minY, maxY, maxSlope, sink, foundation,
				rotate, value);
	}

	public int sizeX() {
		return layers.isEmpty() || layers.getFirst().isEmpty() ? 0 : layers.getFirst().getFirst().length();
	}

	public int sizeY() {
		return layers.size();
	}

	public int sizeZ() {
		return layers.isEmpty() ? 0 : layers.getFirst().size();
	}

	/** Palette key at (x, y, z) in template space, or 0 for a kept cell. */
	public char key(int x, int y, int z) {
		char key = layers.get(y).get(z).charAt(x);
		return key == '.' || key == ' ' ? 0 : key;
	}

	/** How many cells use palette key {@code key}. */
	public int count(char key) {
		int count = 0;
		for (List<String> layer : layers) for (String row : layer) for (int x = 0; x < row.length(); x++) if (row.charAt(x) == key) count++;
		return count;
	}
}
