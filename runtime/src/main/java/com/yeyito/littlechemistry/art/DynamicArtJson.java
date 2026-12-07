package com.yeyito.littlechemistry.art;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.List;

/** Catalog JSON of a definition's {@link DynamicArtSpec} (key {@code art}, catalog format 30 and later). */
public final class DynamicArtJson {
	private DynamicArtJson() {
	}

	public static JsonObject encode(DynamicArtSpec art) {
		JsonObject encoded = new JsonObject();
		JsonArray paintings = new JsonArray();
		for (DynamicPaintingSpec painting : art.paintings()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", painting.id());
			value.addProperty("slot", painting.slot());
			value.addProperty("title", painting.title());
			if (!painting.author().isEmpty()) value.addProperty("author", painting.author());
			value.addProperty("width", painting.width());
			value.addProperty("height", painting.height());
			value.addProperty("placeable", painting.placeable());
			value.add("texture", texture(painting.texture()));
			paintings.add(value);
		}
		if (!paintings.isEmpty()) encoded.add("paintings", paintings);
		JsonArray patterns = new JsonArray();
		for (DynamicBannerPatternSpec pattern : art.patterns()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", pattern.id());
			value.addProperty("slot", pattern.slot());
			value.addProperty("name", pattern.name());
			value.add("banner", texture(pattern.banner()));
			if (pattern.shield() != null) value.add("shield", texture(pattern.shield()));
			patterns.add(value);
		}
		if (!patterns.isEmpty()) encoded.add("patterns", patterns);
		return encoded;
	}

	public static DynamicArtSpec decode(JsonObject encoded) {
		List<DynamicPaintingSpec> paintings = new ArrayList<>();
		if (encoded.has("paintings")) {
			for (var element : encoded.getAsJsonArray("paintings")) {
				JsonObject value = element.getAsJsonObject();
				paintings.add(new DynamicPaintingSpec(value.get("id").getAsString(), value.get("title").getAsString(),
						value.has("author") ? value.get("author").getAsString() : "", value.get("width").getAsInt(),
						value.get("height").getAsInt(), texture(value.getAsJsonObject("texture")),
						!value.has("placeable") || value.get("placeable").getAsBoolean(), value.get("slot").getAsInt()));
			}
		}
		List<DynamicBannerPatternSpec> patterns = new ArrayList<>();
		if (encoded.has("patterns")) {
			for (var element : encoded.getAsJsonArray("patterns")) {
				JsonObject value = element.getAsJsonObject();
				patterns.add(new DynamicBannerPatternSpec(value.get("id").getAsString(), value.get("name").getAsString(),
						texture(value.getAsJsonObject("banner")),
						value.has("shield") ? texture(value.getAsJsonObject("shield")) : null, value.get("slot").getAsInt()));
			}
		}
		return new DynamicArtSpec(paintings, patterns);
	}

	private static JsonObject texture(DynamicTextureSpec texture) {
		JsonObject encoded = new JsonObject();
		JsonArray palette = new JsonArray();
		texture.palette().forEach(palette::add);
		encoded.add("palette", palette);
		JsonArray rows = new JsonArray();
		texture.rows().forEach(rows::add);
		encoded.add("rows", rows);
		return encoded;
	}

	private static DynamicTextureSpec texture(JsonObject encoded) {
		List<String> palette = new ArrayList<>();
		encoded.getAsJsonArray("palette").forEach(value -> palette.add(value.getAsString()));
		List<String> rows = new ArrayList<>();
		encoded.getAsJsonArray("rows").forEach(value -> rows.add(value.getAsString()));
		return new DynamicTextureSpec(palette, rows);
	}
}
