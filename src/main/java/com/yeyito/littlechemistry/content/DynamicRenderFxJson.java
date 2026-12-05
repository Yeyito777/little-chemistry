package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Catalog JSON for {@link DynamicRenderFx} (the {@code renderFx} entry field, catalog format 30). */
public final class DynamicRenderFxJson {
	private DynamicRenderFxJson() {
	}

	public static JsonObject encode(DynamicRenderFx fx) {
		JsonObject encoded = new JsonObject();
		JsonArray glows = new JsonArray();
		for (DynamicGlowLayer glow : fx.glows()) {
			JsonObject value = new JsonObject();
			value.addProperty("target", glow.target());
			value.add("texture", texture(glow.texture()));
			value.addProperty("intensity", glow.intensity());
			glows.add(value);
		}
		if (!glows.isEmpty()) encoded.add("glows", glows);
		JsonArray animations = new JsonArray();
		for (DynamicTextureAnimation animation : fx.animations()) {
			JsonObject value = new JsonObject();
			value.addProperty("target", animation.target());
			JsonArray frames = new JsonArray();
			animation.frames().forEach(frame -> frames.add(texture(frame)));
			value.add("frames", frames);
			value.addProperty("frameTicks", animation.frameTicks());
			if (!animation.frameTimes().isEmpty()) {
				JsonArray times = new JsonArray();
				animation.frameTimes().forEach(times::add);
				value.add("frameTimes", times);
			}
			if (animation.interpolate()) value.addProperty("interpolate", true);
			animations.add(value);
		}
		if (!animations.isEmpty()) encoded.add("animations", animations);
		JsonArray beams = new JsonArray();
		for (DynamicBeamStyle beam : fx.beams()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", beam.id());
			value.addProperty("kind", beam.kind().serializedName());
			value.addProperty("color", hex(beam.color()));
			value.addProperty("endColor", hex(beam.endColor()));
			value.addProperty("width", beam.width());
			value.addProperty("endWidth", beam.endWidth());
			if (beam.texture() != null) value.add("texture", texture(beam.texture()));
			value.addProperty("glow", beam.glow());
			value.addProperty("wobble", beam.wobble());
			value.addProperty("wobbleSpeed", beam.wobbleSpeed());
			value.addProperty("scroll", beam.scroll());
			value.addProperty("segments", beam.segments());
			value.addProperty("sag", beam.sag());
			value.addProperty("durationTicks", beam.durationTicks());
			value.addProperty("fadeTicks", beam.fadeTicks());
			value.addProperty("trailTicks", beam.trailTicks());
			value.addProperty("trigger", beam.trigger().serializedName());
			beams.add(value);
		}
		if (!beams.isEmpty()) encoded.add("beams", beams);
		return encoded;
	}

	public static DynamicRenderFx decode(JsonObject encoded) {
		List<DynamicGlowLayer> glows = new ArrayList<>();
		if (encoded.has("glows")) {
			for (JsonElement element : encoded.getAsJsonArray("glows")) {
				JsonObject value = element.getAsJsonObject();
				glows.add(new DynamicGlowLayer(value.get("target").getAsString(), texture(value.getAsJsonObject("texture")),
						value.has("intensity") ? value.get("intensity").getAsString() : "1"));
			}
		}
		List<DynamicTextureAnimation> animations = new ArrayList<>();
		if (encoded.has("animations")) {
			for (JsonElement element : encoded.getAsJsonArray("animations")) {
				JsonObject value = element.getAsJsonObject();
				List<DynamicTextureSpec> frames = new ArrayList<>();
				value.getAsJsonArray("frames").forEach(frame -> frames.add(texture(frame.getAsJsonObject())));
				List<Integer> times = new ArrayList<>();
				if (value.has("frameTimes")) value.getAsJsonArray("frameTimes").forEach(time -> times.add(time.getAsInt()));
				animations.add(new DynamicTextureAnimation(value.get("target").getAsString(), frames,
						value.get("frameTicks").getAsInt(), times,
						value.has("interpolate") && value.get("interpolate").getAsBoolean()));
			}
		}
		List<DynamicBeamStyle> beams = new ArrayList<>();
		if (encoded.has("beams")) {
			for (JsonElement element : encoded.getAsJsonArray("beams")) {
				JsonObject value = element.getAsJsonObject();
				beams.add(new DynamicBeamStyle(value.get("id").getAsString(),
						DynamicBeamKind.parse(value.get("kind").getAsString()),
						argb(value.get("color").getAsString()), argb(value.get("endColor").getAsString()),
						value.get("width").getAsFloat(), value.get("endWidth").getAsFloat(),
						value.has("texture") ? texture(value.getAsJsonObject("texture")) : null,
						value.get("glow").getAsBoolean(), value.get("wobble").getAsFloat(),
						value.get("wobbleSpeed").getAsFloat(), value.get("scroll").getAsFloat(),
						value.get("segments").getAsInt(), value.get("sag").getAsFloat(),
						value.get("durationTicks").getAsInt(), value.get("fadeTicks").getAsInt(),
						value.get("trailTicks").getAsInt(), DynamicTrailTrigger.parse(value.get("trigger").getAsString())));
			}
		}
		return new DynamicRenderFx(glows, animations, beams);
	}

	private static String hex(int argb) {
		return String.format(Locale.ROOT, "%08X", argb);
	}

	private static int argb(String hex) {
		return (int) Long.parseLong(hex, 16);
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
