package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Re-renders every texture of a real catalog and checks each PNG is byte-identical to the asset written when it was
 * created. Point LC_CATALOG at a copy of world/little-chemistry/dynamic-content.json with its assets/ beside it.
 */
@EnabledIfEnvironmentVariable(named = "LC_CATALOG", matches = ".+")
class LiveCatalogTextureCompatibilityTest {
	@Test
	void everyStoredTextureRendersToItsStoredAsset() throws Exception {
		Path catalog = Path.of(System.getenv("LC_CATALOG"));
		Path assets = catalog.resolveSibling("assets");
		JsonObject root = JsonParser.parseString(Files.readString(catalog)).getAsJsonObject();
		List<String> missing = new ArrayList<>();
		int[] counts = new int[3];
		for (JsonElement definition : root.getAsJsonArray("definitions")) {
			String name = definition.getAsJsonObject().get("name").getAsString();
			walk(definition, name, assets, missing, counts);
		}
		System.out.printf("textures=%d matchedAssets=%d armorSheets=%d unmatched=%d%n", counts[0], counts[1], counts[2],
				missing.size());
		missing.stream().limit(20).forEach(System.out::println);
		assertTrue(counts[0] > 0);
		assertEquals(List.of(), missing);
	}

	private static void walk(JsonElement element, String path, Path assets, List<String> missing, int[] counts)
			throws Exception {
		if (element.isJsonArray()) {
			int index = 0;
			for (JsonElement child : element.getAsJsonArray()) walk(child, path + "[" + index++ + "]", assets, missing, counts);
			return;
		}
		if (!element.isJsonObject()) return;
		JsonObject object = element.getAsJsonObject();
		if (object.has("palette") && object.has("rows") && object.get("rows").isJsonArray()) {
			List<String> palette = strings(object.getAsJsonArray("palette"));
			List<String> rows = strings(object.getAsJsonArray("rows"));
			byte[] png;
			if (path.endsWith(".armorDisplayTexture")) {
				png = new DynamicArmorDisplayTextureSpec(palette, rows).renderPng();
				counts[2]++;
			} else {
				png = new DynamicTextureSpec(palette, rows).renderPng();
			}
			counts[0]++;
			Path asset = assets.resolve(DynamicTextureAsset.sha256(png) + ".png");
			if (Files.isRegularFile(asset)) {
				counts[1]++;
				assertTrue(java.util.Arrays.equals(png, Files.readAllBytes(asset)), path);
			} else {
				missing.add(path);
			}
			return;
		}
		for (var entry : object.entrySet()) walk(entry.getValue(), path + "." + entry.getKey(), assets, missing, counts);
	}

	private static List<String> strings(JsonArray array) {
		List<String> values = new ArrayList<>();
		array.forEach(value -> values.add(value.getAsString()));
		return values;
	}
}
