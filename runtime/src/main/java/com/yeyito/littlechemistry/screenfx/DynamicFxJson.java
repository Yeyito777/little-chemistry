package com.yeyito.littlechemistry.screenfx;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/** Canonical catalog JSON for {@link DynamicFxSpec}; neutral layers are omitted. */
public final class DynamicFxJson {
	private DynamicFxJson() {
	}

	public static JsonObject encode(DynamicFxSpec spec) {
		JsonObject encoded = new JsonObject();
		if (spec.light() != null) {
			JsonObject light = new JsonObject();
			light.addProperty("level", spec.light().level());
			light.addProperty("color", hex(spec.light().color(), 6));
			JsonArray when = new JsonArray();
			for (DynamicLightSpec.When situation : DynamicLightSpec.When.values()) {
				if (spec.light().shines(situation)) when.add(situation.serializedName());
			}
			light.add("when", when);
			if (spec.light().state() != null) light.addProperty("state", spec.light().state());
			if (spec.light().dimColor() != DynamicLightSpec.NO_DIM_COLOR) {
				light.addProperty("dimColor", hex(spec.light().dimColor(), 6));
			}
			encoded.add("light", light);
		}
		if (!spec.effects().isEmpty()) {
			JsonArray effects = new JsonArray();
			for (DynamicScreenEffect effect : spec.effects()) effects.add(encodeEffect(effect));
			encoded.add("effects", effects);
		}
		if (!spec.overlays().isEmpty()) {
			JsonArray overlays = new JsonArray();
			for (DynamicFxOverlay overlay : spec.overlays()) {
				JsonObject value = new JsonObject();
				value.addProperty("id", overlay.id());
				JsonArray palette = new JsonArray();
				overlay.texture().palette().forEach(palette::add);
				JsonArray rows = new JsonArray();
				overlay.texture().rows().forEach(rows::add);
				JsonObject texture = new JsonObject();
				texture.add("palette", palette);
				texture.add("rows", rows);
				value.add("texture", texture);
				overlays.add(value);
			}
			encoded.add("overlays", overlays);
		}
		return encoded;
	}

	/** The spec for an AI ingredient description: like {@link #encode} with overlay pictures reduced to their size. */
	public static JsonObject describe(DynamicFxSpec spec) {
		JsonObject described = encode(spec);
		if (described.has("overlays")) {
			JsonArray overlays = new JsonArray();
			for (DynamicFxOverlay overlay : spec.overlays()) {
				overlays.add(overlay.id() + " (" + overlay.texture().width() + "x" + overlay.texture().height()
						+ " full-screen picture)");
			}
			described.add("overlays", overlays);
		}
		return described;
	}

	public static DynamicFxSpec decode(JsonObject encoded) {
		DynamicLightSpec light = null;
		if (encoded.has("light")) {
			JsonObject value = encoded.getAsJsonObject("light");
			EnumSet<DynamicLightSpec.When> when = EnumSet.noneOf(DynamicLightSpec.When.class);
			for (JsonElement situation : value.getAsJsonArray("when")) {
				when.add(DynamicLightSpec.When.parse(situation.getAsString()));
			}
			light = new DynamicLightSpec(value.get("level").getAsInt(), parseHex(value.get("color").getAsString()), when,
					value.has("state") ? value.get("state").getAsString() : null,
					value.has("dimColor") ? parseHex(value.get("dimColor").getAsString()) : DynamicLightSpec.NO_DIM_COLOR);
		}
		List<DynamicScreenEffect> effects = new ArrayList<>();
		if (encoded.has("effects")) {
			for (JsonElement element : encoded.getAsJsonArray("effects")) effects.add(decodeEffect(element.getAsJsonObject()));
		}
		List<DynamicFxOverlay> overlays = new ArrayList<>();
		if (encoded.has("overlays")) {
			for (JsonElement element : encoded.getAsJsonArray("overlays")) {
				JsonObject value = element.getAsJsonObject();
				JsonObject texture = value.getAsJsonObject("texture");
				List<String> palette = new ArrayList<>();
				texture.getAsJsonArray("palette").forEach(color -> palette.add(color.getAsString()));
				List<String> rows = new ArrayList<>();
				texture.getAsJsonArray("rows").forEach(row -> rows.add(row.getAsString()));
				overlays.add(new DynamicFxOverlay(value.get("id").getAsString(), new DynamicTextureSpec(palette, rows)));
			}
		}
		return new DynamicFxSpec(light, effects, overlays);
	}

	public static JsonObject encodeEffect(DynamicScreenEffect effect) {
		JsonObject value = new JsonObject();
		value.addProperty("id", effect.id());
		value.addProperty("trigger", effect.trigger().serialized());
		value.addProperty("attack", effect.attack());
		value.addProperty("hold", effect.hold());
		value.addProperty("release", effect.release());
		if (effect.shake() > 0) {
			value.addProperty("shake", effect.shake());
			value.addProperty("shakeFrequency", effect.shakeFrequency());
		}
		if (effect.fov() != 1) value.addProperty("fov", effect.fov());
		if (effect.roll() != 0) value.addProperty("roll", effect.roll());
		if ((effect.tint() >>> 24) != 0) value.addProperty("tint", hex(effect.tint(), 8));
		if (effect.vignette() > 0) {
			value.addProperty("vignette", effect.vignette());
			value.addProperty("vignetteColor", hex(effect.vignetteColor(), 6));
		}
		if (effect.overlay() != null) {
			value.addProperty("overlay", effect.overlay());
			value.addProperty("overlayAlpha", effect.overlayAlpha());
		}
		if (effect.blur() > 0) value.addProperty("blur", effect.blur());
		if (effect.distortion() > 0) {
			value.addProperty("distortion", effect.distortion());
			value.addProperty("distortionSpeed", effect.distortionSpeed());
		}
		if (effect.saturation() != 1) value.addProperty("saturation", effect.saturation());
		if (effect.contrast() != 1) value.addProperty("contrast", effect.contrast());
		if (effect.brightness() != 0) value.addProperty("brightness", effect.brightness());
		if (effect.aberration() > 0) value.addProperty("aberration", effect.aberration());
		if (effect.hasFog()) {
			value.addProperty("fogColor", hex(effect.fogColor(), 6));
			value.addProperty("fogStart", effect.fogStart());
			value.addProperty("fogEnd", effect.fogEnd());
		}
		if (effect.pulseHz() > 0) {
			value.addProperty("pulseHz", effect.pulseHz());
			value.addProperty("pulseDepth", effect.pulseDepth());
		}
		return value;
	}

	public static DynamicScreenEffect decodeEffect(JsonObject value) {
		return new DynamicScreenEffect(
				value.get("id").getAsString(),
				DynamicFxTrigger.parse(value.get("trigger").getAsString()),
				f(value, "attack", 0), f(value, "hold", 0), f(value, "release", 0),
				f(value, "shake", 0), f(value, "shakeFrequency", 12),
				f(value, "fov", 1), f(value, "roll", 0),
				value.has("tint") ? parseHex(value.get("tint").getAsString()) : 0,
				value.has("vignetteColor") ? parseHex(value.get("vignetteColor").getAsString()) : 0,
				f(value, "vignette", 0),
				value.has("overlay") ? value.get("overlay").getAsString() : null, f(value, "overlayAlpha", 0),
				f(value, "blur", 0), f(value, "distortion", 0), f(value, "distortionSpeed", 1),
				f(value, "saturation", 1), f(value, "contrast", 1), f(value, "brightness", 0), f(value, "aberration", 0),
				value.has("fogColor") ? parseHex(value.get("fogColor").getAsString()) : 0,
				f(value, "fogStart", 0), f(value, "fogEnd", 0),
				f(value, "pulseHz", 0), f(value, "pulseDepth", 0));
	}

	private static float f(JsonObject value, String name, float fallback) {
		return value.has(name) ? value.get(name).getAsFloat() : fallback;
	}

	private static String hex(int value, int digits) {
		return digits == 6 ? String.format(Locale.ROOT, "%06X", value & 0xFFFFFF)
				: String.format(Locale.ROOT, "%08X", value);
	}

	private static int parseHex(String text) {
		return (int) Long.parseLong(text, 16);
	}
}
