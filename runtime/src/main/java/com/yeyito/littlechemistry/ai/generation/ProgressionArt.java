package com.yeyito.littlechemistry.ai.generation;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 16x16 ARGB pictures of vanilla items for previews (installed item texture, else the block's side), or null. */
public final class ProgressionArt {
	private static final Map<String, int[]> CACHE = new ConcurrentHashMap<>();
	private static final int[] MISSING = new int[0];

	private ProgressionArt() {
	}

	public static int @Nullable [] item(String itemId) {
		int[] pixels = CACHE.computeIfAbsent(itemId, ProgressionArt::load);
		return pixels == MISSING ? null : pixels;
	}

	private static int[] load(String itemId) {
		Identifier id = Identifier.tryParse(itemId);
		if (id == null) return MISSING;
		String prefix = id.getNamespace().equals("minecraft") ? "" : id.getNamespace() + "/";
		for (String folder : new String[] {"item/", "block/"}) {
			try {
				BufferedImage image = MinecraftReferenceExporter.image(prefix + folder + id.getPath() + ".json");
				int[] pixels = new int[256];
				for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
					pixels[y * 16 + x] = image.getRGB(x * image.getWidth() / 16, y * image.getHeight() / 16);
				}
				return pixels;
			} catch (Exception missing) {
				// Try the next folder.
			}
		}
		var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
		if (block != null) {
			VanillaBlockArt.Art art = VanillaBlockArt.of(block.defaultBlockState());
			if (art != null && art.side() != null) return art.side();
		}
		return MISSING;
	}
}
