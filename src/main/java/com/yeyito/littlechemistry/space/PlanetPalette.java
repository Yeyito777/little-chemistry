package com.yeyito.littlechemistry.space;

/**
 * Colours the planet seen from space by biome. The server only knows biome ids, temperatures, and water colours (grass
 * and foliage colours come from client resources), so land is coloured by what a biome's surface looks like from orbit.
 */
public final class PlanetPalette {
	private PlanetPalette() {
	}

	/**
	 * @param path        biome id path, e.g. {@code deep_lukewarm_ocean}
	 * @param ocean       whether the biome is tagged as ocean
	 * @param river       whether the biome is tagged as river
	 * @param temperature base temperature
	 * @param waterColor  RGB water colour of the biome
	 * @return RGB colour seen from orbit
	 */
	public static int color(String path, boolean ocean, boolean river, float temperature, int waterColor) {
		String p = path == null ? "" : path;
		boolean frozen = p.contains("frozen") || p.contains("ice");
		if (ocean || p.contains("ocean")) {
			if (frozen) return mix(darken(waterColor, 0.5), 0xDCE8F0, 0.78);
			double depth = p.contains("deep") ? 0.38 : 0.5;
			return mix(darken(waterColor, depth), 0x0B1E46, 0.35);
		}
		if (river || p.contains("river")) {
			return frozen ? 0xC9DCEB : mix(darken(waterColor, 0.62), 0x1B3A6E, 0.25);
		}
		if (p.contains("snowy_beach")) return 0xE4ECEF;
		if (p.contains("stony_shore")) return 0x86878A;
		if (p.contains("beach")) return 0xD8CB97;
		if (p.contains("mushroom")) return 0x8E7A90;
		if (p.contains("cherry")) return 0xD9A3BE;
		if (p.contains("pale_garden")) return 0x8D978D;
		if (p.contains("badlands")) return p.contains("wooded") ? 0xA56A3E : 0xB45F38;
		if (p.contains("desert")) return 0xD9C78C;
		if (p.contains("ice_spikes") || p.contains("frozen_peaks") || p.contains("jagged_peaks")
				|| p.contains("snowy_slopes") || p.contains("snowy_plains")) return 0xEEF3F7;
		if (p.contains("grove")) return 0xD3E0DF;
		if (p.contains("snowy_taiga")) return 0xC7D4D2;
		if (p.contains("stony_peaks")) return 0x9A9890;
		if (p.contains("windswept_forest")) return 0x4E6E48;
		if (p.contains("windswept")) return 0x7E8A78;
		if (p.contains("savanna")) return p.contains("windswept") ? 0x9A9658 : 0xA5A257;
		if (p.contains("bamboo_jungle")) return 0x3B8A24;
		if (p.contains("sparse_jungle")) return 0x4B8F30;
		if (p.contains("jungle")) return 0x2E7A1F;
		if (p.contains("mangrove")) return 0x3E5C2B;
		if (p.contains("swamp")) return 0x4B6436;
		if (p.contains("dark_forest")) return 0x2F5A21;
		if (p.contains("birch")) return 0x5C9440;
		if (p.contains("flower_forest")) return 0x5B9A3C;
		if (p.contains("forest")) return 0x4A8732;
		if (p.contains("old_growth") || p.contains("taiga")) return 0x3E6A46;
		if (p.contains("meadow")) return 0x86B65A;
		if (p.contains("plains")) return 0x7AAE4A;
		if (temperature < 0.15F) return 0xE6EDF1;
		if (temperature > 1.5F) return 0xD3BF86;
		return 0x6E9C44;
	}

	static int darken(int rgb, double factor) {
		int r = (int) Math.round(((rgb >> 16) & 0xFF) * factor);
		int g = (int) Math.round(((rgb >> 8) & 0xFF) * factor);
		int b = (int) Math.round((rgb & 0xFF) * factor);
		return (r << 16) | (g << 8) | b;
	}

	static int mix(int a, int b, double t) {
		int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bl = (int) Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
