package com.yeyito.littlechemistry.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The catalog encoding of {@link DynamicScreenSpec} (definition key {@code screens}, catalog format 30). */
public final class ScreenJson {
	private ScreenJson() {
	}

	public static JsonObject encode(DynamicScreenSpec spec) {
		JsonObject encoded = new JsonObject();
		JsonArray screens = new JsonArray();
		for (DynamicScreen screen : spec.screens()) screens.add(encodeScreen(screen));
		encoded.add("screens", screens);
		JsonArray displays = new JsonArray();
		for (DynamicDisplay display : spec.displays()) displays.add(encodeDisplay(display));
		encoded.add("displays", displays);
		JsonObject textures = new JsonObject();
		spec.textures().forEach((id, texture) -> textures.add(id, texture(texture)));
		encoded.add("textures", textures);
		if (spec.theme() != null) encoded.addProperty("theme", spec.theme());
		if (spec.book() != null) {
			JsonObject book = new JsonObject();
			book.addProperty("title", spec.book().title());
			book.addProperty("author", spec.book().author());
			JsonArray pages = new JsonArray();
			spec.book().pages().forEach(pages::add);
			book.add("pages", pages);
			encoded.add("book", book);
		}
		return encoded;
	}

	/** A compact summary for the AI's view of existing content: screens, widget bindings, displays, the book. */
	public static JsonObject describe(DynamicScreenSpec spec) {
		JsonObject result = new JsonObject();
		JsonArray screens = new JsonArray();
		for (DynamicScreen screen : spec.screens()) {
			JsonObject entry = new JsonObject();
			entry.addProperty("id", screen.id());
			entry.addProperty("title", screen.title());
			if (screen.openOnUse()) entry.addProperty("openOnUse", true);
			JsonArray controls = new JsonArray();
			for (DynamicWidget widget : screen.widgets()) {
				if (widget.id() == null && widget.binding() == null) continue;
				controls.add(widget.kind().serializedName() + (widget.id() == null ? "" : " " + widget.id())
						+ (widget.binding() == null ? "" : " -> " + widget.binding()));
			}
			entry.add("controls", controls);
			screens.add(entry);
		}
		if (!screens.isEmpty()) result.add("screens", screens);
		JsonArray displays = new JsonArray();
		for (DynamicDisplay display : spec.displays()) {
			displays.add(display.kind() == DynamicDisplay.Kind.TEXT ? "text: " + display.text()
					: "image: " + String.join(",", display.frames()));
		}
		if (!displays.isEmpty()) result.add("displays", displays);
		if (spec.book() != null) result.addProperty("book", spec.book().title() + " (" + spec.book().pages().size() + " pages)");
		return result;
	}

	public static DynamicScreenSpec decode(JsonObject encoded) {
		List<DynamicScreen> screens = new ArrayList<>();
		if (encoded.has("screens")) for (JsonElement value : encoded.getAsJsonArray("screens")) {
			screens.add(decodeScreen(value.getAsJsonObject()));
		}
		List<DynamicDisplay> displays = new ArrayList<>();
		if (encoded.has("displays")) for (JsonElement value : encoded.getAsJsonArray("displays")) {
			displays.add(decodeDisplay(value.getAsJsonObject()));
		}
		Map<String, DynamicTextureSpec> textures = new LinkedHashMap<>();
		if (encoded.has("textures")) {
			for (Map.Entry<String, JsonElement> entry : encoded.getAsJsonObject("textures").entrySet()) {
				textures.put(entry.getKey(), texture(entry.getValue().getAsJsonObject()));
			}
		}
		DynamicBook book = null;
		if (encoded.has("book")) {
			JsonObject value = encoded.getAsJsonObject("book");
			List<String> pages = new ArrayList<>();
			value.getAsJsonArray("pages").forEach(page -> pages.add(page.getAsString()));
			book = new DynamicBook(value.get("title").getAsString(), value.get("author").getAsString(), pages);
		}
		return new DynamicScreenSpec(screens, displays, textures, book, string(encoded, "theme"));
	}

	static JsonObject encodeScreen(DynamicScreen screen) {
		JsonObject value = new JsonObject();
		value.addProperty("id", screen.id());
		value.addProperty("title", screen.title());
		value.addProperty("width", screen.width());
		value.addProperty("height", screen.height());
		value.addProperty("background", hex(screen.background()));
		if (screen.backgroundTexture() != null) value.addProperty("backgroundTexture", screen.backgroundTexture());
		value.addProperty("titleColor", hex(screen.titleColor()));
		value.addProperty("playerInventoryX", screen.playerInventoryX());
		value.addProperty("playerInventoryY", screen.playerInventoryY());
		value.addProperty("openOnUse", screen.openOnUse());
		value.add("widgets", encodeWidgets(screen.widgets()));
		return value;
	}

	static DynamicScreen decodeScreen(JsonObject value) {
		return new DynamicScreen(value.get("id").getAsString(), string(value, "title"), value.get("width").getAsInt(),
				value.get("height").getAsInt(), argb(value.get("background").getAsString()),
				string(value, "backgroundTexture"), argb(value.get("titleColor").getAsString()),
				value.get("playerInventoryX").getAsInt(), value.get("playerInventoryY").getAsInt(),
				value.get("openOnUse").getAsBoolean(), decodeWidgets(value.getAsJsonArray("widgets")));
	}

	public static JsonArray encodeWidgets(List<DynamicWidget> widgets) {
		JsonArray array = new JsonArray();
		for (DynamicWidget widget : widgets) array.add(encodeWidget(widget));
		return array;
	}

	public static List<DynamicWidget> decodeWidgets(JsonArray array) {
		List<DynamicWidget> widgets = new ArrayList<>();
		if (array != null) for (JsonElement value : array) widgets.add(decodeWidget(value.getAsJsonObject()));
		return widgets;
	}

	static JsonObject encodeWidget(DynamicWidget widget) {
		JsonObject value = new JsonObject();
		value.addProperty("kind", widget.kind().serializedName());
		if (widget.id() != null) value.addProperty("id", widget.id());
		value.addProperty("x", widget.x());
		value.addProperty("y", widget.y());
		value.addProperty("width", widget.width());
		value.addProperty("height", widget.height());
		if (widget.text() != null) value.addProperty("text", widget.text());
		if (widget.binding() != null) value.addProperty("binding", widget.binding());
		if (widget.when() != null) value.addProperty("when", widget.when());
		if (widget.enabledWhen() != null) value.addProperty("enabledWhen", widget.enabledWhen());
		value.addProperty("color", hex(widget.color()));
		value.addProperty("background", hex(widget.background()));
		value.addProperty("border", hex(widget.border()));
		if (widget.texture() != null) value.addProperty("texture", widget.texture());
		if (!widget.frames().isEmpty()) value.add("frames", strings(widget.frames()));
		value.addProperty("frameTicks", widget.frameTicks());
		value.addProperty("min", widget.min());
		value.addProperty("max", widget.max());
		value.addProperty("step", widget.step());
		value.addProperty("slot", widget.slot());
		value.addProperty("scale", widget.scale());
		value.addProperty("align", widget.align().name().toLowerCase(Locale.ROOT));
		value.addProperty("direction", widget.direction().name().toLowerCase(Locale.ROOT));
		value.addProperty("shadow", widget.shadow());
		if (widget.tab() != null) value.addProperty("tab", widget.tab());
		if (widget.tooltip() != null) value.addProperty("tooltip", widget.tooltip());
		if (!widget.options().isEmpty()) value.add("options", strings(widget.options()));
		if (widget.slice() > 0) value.addProperty("slice", widget.slice());
		if (widget.gauge() != DynamicWidget.Gauge.BAR) value.addProperty("gauge", widget.gauge().name().toLowerCase(Locale.ROOT));
		if (widget.segments() > 0) value.addProperty("segments", widget.segments());
		if (widget.hold()) value.addProperty("hold", true);
		if (widget.ellipsis()) value.addProperty("ellipsis", true);
		if (widget.sample() != null) value.addProperty("sample", widget.sample());
		if (widget.animation() != DynamicWidget.Animation.NONE) {
			value.addProperty("animation", widget.animation().name().toLowerCase(Locale.ROOT));
		}
		return value;
	}

	static DynamicWidget decodeWidget(JsonObject value) {
		DynamicWidget.Builder b = new DynamicWidget.Builder();
		b.kind = DynamicWidget.Kind.parse(value.get("kind").getAsString());
		b.id = string(value, "id");
		b.x = value.get("x").getAsInt();
		b.y = value.get("y").getAsInt();
		b.width = value.get("width").getAsInt();
		b.height = value.get("height").getAsInt();
		b.text = string(value, "text");
		b.binding = string(value, "binding");
		b.when = string(value, "when");
		b.enabledWhen = string(value, "enabledWhen");
		b.color = argb(value.get("color").getAsString());
		b.background = argb(value.get("background").getAsString());
		b.border = argb(value.get("border").getAsString());
		b.texture = string(value, "texture");
		b.frames = value.has("frames") ? strings(value.getAsJsonArray("frames")) : List.of();
		b.frameTicks = value.get("frameTicks").getAsInt();
		b.min = value.get("min").getAsDouble();
		b.max = value.get("max").getAsDouble();
		b.step = value.get("step").getAsDouble();
		b.slot = value.get("slot").getAsInt();
		b.scale = value.get("scale").getAsInt();
		b.align = DynamicWidget.Align.parse(value.get("align").getAsString());
		b.direction = DynamicWidget.Direction.parse(value.get("direction").getAsString());
		b.shadow = value.get("shadow").getAsBoolean();
		b.tab = string(value, "tab");
		b.tooltip = string(value, "tooltip");
		b.options = value.has("options") ? strings(value.getAsJsonArray("options")) : List.of();
		// Added later; older catalogs simply don't have them.
		if (value.has("slice")) b.slice = value.get("slice").getAsInt();
		if (value.has("gauge")) b.gauge = DynamicWidget.Gauge.parse(value.get("gauge").getAsString());
		if (value.has("segments")) b.segments = value.get("segments").getAsInt();
		if (value.has("hold")) b.hold = value.get("hold").getAsBoolean();
		if (value.has("ellipsis")) b.ellipsis = value.get("ellipsis").getAsBoolean();
		if (value.has("sample")) b.sample = value.get("sample").getAsString();
		if (value.has("animation")) b.animation = DynamicWidget.Animation.parse(value.get("animation").getAsString());
		return b.build();
	}

	static JsonObject encodeDisplay(DynamicDisplay display) {
		JsonObject value = new JsonObject();
		value.addProperty("kind", display.kind().name().toLowerCase(Locale.ROOT));
		if (display.text() != null) value.addProperty("text", display.text());
		if (!display.frames().isEmpty()) value.add("frames", strings(display.frames()));
		value.addProperty("frameTicks", display.frameTicks());
		value.addProperty("x", display.x());
		value.addProperty("y", display.y());
		value.addProperty("z", display.z());
		value.addProperty("facing", display.facing().name().toLowerCase(Locale.ROOT));
		value.addProperty("yaw", display.yaw());
		value.addProperty("pitch", display.pitch());
		value.addProperty("scale", display.scale());
		value.addProperty("width", display.width());
		value.addProperty("height", display.height());
		value.addProperty("color", hex(display.color()));
		value.addProperty("background", hex(display.background()));
		value.addProperty("shadow", display.shadow());
		value.addProperty("glow", display.glow());
		value.addProperty("seeThrough", display.seeThrough());
		value.addProperty("align", display.align().name().toLowerCase(Locale.ROOT));
		value.addProperty("lineWidth", display.lineWidth());
		value.addProperty("range", display.range());
		if (display.when() != null) value.addProperty("when", display.when());
		return value;
	}

	static DynamicDisplay decodeDisplay(JsonObject value) {
		return new DynamicDisplay(DynamicDisplay.Kind.parse(value.get("kind").getAsString()), string(value, "text"),
				value.has("frames") ? strings(value.getAsJsonArray("frames")) : List.of(),
				value.get("frameTicks").getAsInt(), value.get("x").getAsDouble(), value.get("y").getAsDouble(),
				value.get("z").getAsDouble(), DynamicDisplay.Facing.parse(value.get("facing").getAsString()),
				value.get("yaw").getAsFloat(), value.get("pitch").getAsFloat(), value.get("scale").getAsFloat(),
				value.get("width").getAsFloat(), value.get("height").getAsFloat(),
				argb(value.get("color").getAsString()), argb(value.get("background").getAsString()),
				value.get("shadow").getAsBoolean(), value.get("glow").getAsBoolean(),
				value.get("seeThrough").getAsBoolean(), DynamicWidget.Align.parse(value.get("align").getAsString()),
				value.get("lineWidth").getAsInt(), value.get("range").getAsInt(), string(value, "when"));
	}

	private static String string(JsonObject value, String key) {
		return value.has(key) && !value.get(key).isJsonNull() ? value.get(key).getAsString() : null;
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> strings(JsonArray array) {
		List<String> values = new ArrayList<>();
		array.forEach(value -> values.add(value.getAsString()));
		return values;
	}

	static String hex(int argb) {
		return String.format(Locale.ROOT, "%08X", argb);
	}

	static int argb(String hex) {
		return (int) Long.parseLong(hex, 16);
	}

	static JsonObject texture(DynamicTextureSpec texture) {
		JsonObject encoded = new JsonObject();
		JsonArray palette = new JsonArray();
		texture.palette().forEach(palette::add);
		encoded.add("palette", palette);
		JsonArray rows = new JsonArray();
		texture.rows().forEach(rows::add);
		encoded.add("rows", rows);
		return encoded;
	}

	static DynamicTextureSpec texture(JsonObject encoded) {
		List<String> palette = new ArrayList<>();
		encoded.getAsJsonArray("palette").forEach(value -> palette.add(value.getAsString()));
		List<String> rows = new ArrayList<>();
		encoded.getAsJsonArray("rows").forEach(value -> rows.add(value.getAsString()));
		return new DynamicTextureSpec(palette, rows);
	}
}
