package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Approximate pictures of a vanilla block for previews: the top, side, and bottom textures of its default model (or its
 * cross texture for plants), read from the installed assets and resampled to 16x16. Null when the assets are missing
 * (a dedicated server without client resources); callers then fall back to the block's map colour.
 */
public final class VanillaBlockArt {
	private static final Map<String, Art> CACHE = new ConcurrentHashMap<>();
	private static final Art MISSING = new Art(null, null, null, false);
	/** Grass, leaves, vines, and lily pads ship grey and are tinted by the biome: a plains green stands in. */
	private static final int FOLIAGE = 0xFF79C05A;

	private VanillaBlockArt() {
	}

	/** Faces as 16x16 ARGB; {@code cross} when the model is drawn as crossed planes (use {@code side}). */
	public record Art(int @Nullable [] top, int @Nullable [] side, int @Nullable [] bottom, boolean cross) {
	}

	public static @Nullable Art of(BlockState state) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		Art art = CACHE.computeIfAbsent(id.toString(), ignored -> load(id));
		return art == MISSING ? null : art;
	}

	private static Art load(Identifier block) {
		try {
			JsonObject blockstate = json("assets/" + block.getNamespace() + "/blockstates/" + block.getPath() + ".json");
			Identifier modelId = firstModel(blockstate);
			if (modelId == null) return MISSING;
			Map<String, String> textures = new HashMap<>();
			boolean cross = false;
			boolean tinted = false;
			Identifier current = modelId;
			for (int depth = 0; current != null && depth < 8; depth++) {
				String path = current.getPath();
				if (path.endsWith("block/cross") || path.endsWith("block/tinted_cross") || path.endsWith("flower_pot_cross")
						|| path.endsWith("block/crop")) {
					cross = true;
				}
				if (path.contains("tinted") || path.endsWith("leaves") || path.endsWith("grass_block")) tinted = true;
				JsonObject model = json("assets/" + current.getNamespace() + "/models/" + path + ".json");
				if (model.get("textures") instanceof JsonObject declared) {
					for (var entry : declared.entrySet()) {
						if (entry.getValue().isJsonPrimitive()) textures.putIfAbsent(entry.getKey(), entry.getValue().getAsString());
					}
				}
				current = model.has("parent") ? Identifier.parse(model.get("parent").getAsString()) : null;
			}
			String name = block.getPath();
			if (name.contains("leaves") || name.equals("vine") || name.equals("lily_pad") || name.contains("fern")
					|| name.equals("short_grass") || name.equals("tall_grass")) {
				tinted = true;
			}
			int[] side = picture(textures, tinted, "cross", "plant", "side", "all", "texture", "particle");
			int[] top = cross ? side : picture(textures, tinted && !name.equals("grass_block"), "top", "end", "all", "texture", "particle");
			if (name.equals("grass_block")) top = tint(picture(textures, false, "top"), FOLIAGE);
			int[] bottom = cross ? side : picture(textures, false, "bottom", "end", "all", "texture", "particle");
			return side == null && top == null ? MISSING : new Art(top, side, bottom, cross);
		} catch (IOException | RuntimeException missing) {
			return MISSING;
		}
	}

	private static @Nullable Identifier firstModel(JsonObject blockstate) {
		if (blockstate.get("variants") instanceof JsonObject variants && !variants.entrySet().isEmpty()) {
			String model = model(variants.has("") ? variants.get("") : variants.entrySet().iterator().next().getValue());
			return model == null ? null : Identifier.parse(model);
		}
		if (blockstate.has("multipart") && blockstate.getAsJsonArray("multipart").size() > 0) {
			JsonObject part = blockstate.getAsJsonArray("multipart").get(0).getAsJsonObject();
			String model = model(part.get("apply"));
			return model == null ? null : Identifier.parse(model);
		}
		return null;
	}

	private static @Nullable String model(JsonElement variant) {
		JsonElement chosen = variant.isJsonArray() ? variant.getAsJsonArray().get(0) : variant;
		return chosen.isJsonObject() && chosen.getAsJsonObject().has("model")
				? chosen.getAsJsonObject().get("model").getAsString() : null;
	}

	private static int @Nullable [] picture(Map<String, String> textures, boolean tinted, String... keys) {
		for (String key : keys) {
			String value = textures.get(key);
			for (int hops = 0; value != null && value.startsWith("#") && hops < 8; hops++) value = textures.get(value.substring(1));
			if (value == null) continue;
			Identifier texture = Identifier.parse(value);
			try {
				BufferedImage image = MinecraftReferenceExporter.image(
						(texture.getNamespace().equals("minecraft") ? "" : texture.getNamespace() + "/") + texture.getPath() + ".json");
				int[] pixels = sample(image);
				return tinted ? tint(pixels, FOLIAGE) : pixels;
			} catch (IOException | RuntimeException missing) {
				// Try the next key.
			}
		}
		return null;
	}

	private static int[] sample(BufferedImage image) {
		int[] pixels = new int[256];
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			pixels[y * 16 + x] = image.getRGB(x * image.getWidth() / 16, y * image.getHeight() / 16);
		}
		return pixels;
	}

	private static int @Nullable [] tint(int @Nullable [] pixels, int color) {
		if (pixels == null) return null;
		int[] result = new int[pixels.length];
		for (int index = 0; index < pixels.length; index++) {
			int pixel = pixels[index];
			int r = (pixel >> 16 & 0xFF) * (color >> 16 & 0xFF) / 255;
			int g = (pixel >> 8 & 0xFF) * (color >> 8 & 0xFF) / 255;
			int b = (pixel & 0xFF) * (color & 0xFF) / 255;
			result[index] = pixel & 0xFF000000 | r << 16 | g << 8 | b;
		}
		return result;
	}

	private static JsonObject json(String relative) throws IOException {
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) for (Path root : mod.getRootPaths()) {
			Path path = root.resolve(relative);
			if (Files.isRegularFile(path)) return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
		}
		try (InputStream input = VanillaBlockArt.class.getClassLoader().getResourceAsStream(relative)) {
			if (input != null) return JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
		throw new IOException("Missing " + relative);
	}
}
