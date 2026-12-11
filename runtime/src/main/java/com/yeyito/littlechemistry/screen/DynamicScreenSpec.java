package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Screens, world displays, a written book, and the pictures they draw, attached to any result with
 * {@code GeneratedContentBuilder.screens(...)} (see {@code reference/contracts/screens.md}). A workstation's own screen
 * may use the same widgets through {@code DynamicWorkstationUi.withWidgets(...)}, drawing these textures.
 *
 * <pre>
 * builder.screens(DynamicScreenSpec.create()
 *         .texture("face", DynamicTextureSpec.fromPng("textures/&lt;id&gt;/face.png"))
 *         .screen(DynamicScreen.of("terminal", "Reactor Terminal", 220, 150).withOpenOnUse()
 *                 .widget(DynamicWidget.label(10, 20, "Core {state:temp|1} C").withColor(0xFF40FF40))
 *                 .widget(DynamicWidget.button("vent", 10, 40, 60, 20, "Vent")))
 *         .display(DynamicDisplay.text("{state:temp} C").at(0, 0.9, 0).withGlow(true)));
 * </pre>
 */
public record DynamicScreenSpec(List<DynamicScreen> screens, List<DynamicDisplay> displays,
		Map<String, DynamicTextureSpec> textures, DynamicBook book, String theme) {
	public static final int MAX_SCREENS = 8;
	public static final int MAX_DISPLAYS = 8;
	public static final int MAX_TEXTURES = 32;
	public static final int MAX_TEXTURE_PIXELS = 262_144;

	public DynamicScreenSpec {
		screens = screens == null ? List.of() : List.copyOf(screens);
		displays = displays == null ? List.of() : List.copyOf(displays);
		textures = textures == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(textures));
		theme = ScreenTheme.checkId(theme);
	}

	/** Compatibility constructor for specs without a theme (vanilla look). */
	public DynamicScreenSpec(List<DynamicScreen> screens, List<DynamicDisplay> displays,
			Map<String, DynamicTextureSpec> textures, DynamicBook book) {
		this(screens, displays, textures, book, null);
	}

	/**
	 * Draws this spec's screens (and a workstation's widgets) in a look: {@code "host"} for the mod's own look,
	 * {@code "vanilla"} for the game's grey containers. Unset, new content gets the host's default
	 * ({@link ScreenTheme#defaultForNew}). Colours a widget sets itself are kept.
	 */
	public DynamicScreenSpec withTheme(String id) {
		return new DynamicScreenSpec(screens, displays, textures, book, id);
	}

	/** This spec with the host's default theme when it chose none (for newly generated content). */
	public DynamicScreenSpec withDefaultTheme() {
		String id = ScreenTheme.defaultForNew();
		return theme != null || id == null ? this : withTheme(id);
	}

	/** The look widgets draw in when they don't set colours. */
	public ScreenTheme look() {
		return ScreenTheme.named(theme);
	}

	public static DynamicScreenSpec create() {
		return new DynamicScreenSpec(List.of(), List.of(), Map.of(), null);
	}

	public DynamicScreenSpec screen(DynamicScreen screen) {
		List<DynamicScreen> next = new ArrayList<>(screens);
		next.add(screen);
		return new DynamicScreenSpec(next, displays, textures, book, theme);
	}

	public DynamicScreenSpec display(DynamicDisplay display) {
		List<DynamicDisplay> next = new ArrayList<>(displays);
		next.add(display);
		return new DynamicScreenSpec(screens, next, textures, book, theme);
	}

	/** A picture widgets and displays name by {@code id} ([a-z][a-z0-9_]{0,31}, at most 256x256). */
	public DynamicScreenSpec texture(String id, DynamicTextureSpec texture) {
		Map<String, DynamicTextureSpec> next = new LinkedHashMap<>(textures);
		next.put(id, texture);
		return new DynamicScreenSpec(screens, displays, next, book, theme);
	}

	public DynamicScreenSpec book(DynamicBook value) {
		return new DynamicScreenSpec(screens, displays, textures, value, theme);
	}

	public boolean isEmpty() {
		return screens.isEmpty() && displays.isEmpty() && textures.isEmpty() && book == null && theme == null;
	}

	public DynamicScreen screen(String id) {
		for (DynamicScreen screen : screens) if (screen.id().equals(id)) return screen;
		return null;
	}

	/** The screen using the content opens, or null. */
	public DynamicScreen useScreen() {
		for (DynamicScreen screen : screens) if (screen.openOnUse()) return screen;
		return null;
	}

	/** Checks budgets and cross references; returns this. Messages are written for the model. */
	public DynamicScreenSpec validate() {
		if (screens.size() > MAX_SCREENS) throw new IllegalArgumentException("At most " + MAX_SCREENS + " screens");
		if (displays.size() > MAX_DISPLAYS) throw new IllegalArgumentException("At most " + MAX_DISPLAYS + " displays");
		if (textures.size() > MAX_TEXTURES) throw new IllegalArgumentException("At most " + MAX_TEXTURES + " screen textures");
		Set<String> ids = new HashSet<>();
		int opensOnUse = 0;
		for (DynamicScreen screen : screens) {
			if (!ids.add(screen.id())) ValidationProblems.report("Two screens share the id '" + screen.id() + "'");
			screen.validateWidgets();
			if (screen.openOnUse()) opensOnUse++;
			if (screen.backgroundTexture() != null) requireTexture(screen.backgroundTexture(), "screen '" + screen.id() + "'");
			for (DynamicWidget widget : screen.widgets()) {
				for (String texture : widget.textureIds()) {
					requireTexture(texture, "screen '" + screen.id() + "' widget " + DynamicScreen.describe(widget));
				}
			}
		}
		if (opensOnUse > 1) ValidationProblems.report("Only one screen may open on use");
		if (opensOnUse > 0 && book != null) {
			ValidationProblems.report("Using an item either opens its book or a screen, not both");
		}
		for (DynamicDisplay display : displays) {
			for (String texture : display.frames()) {
				requireTexture(texture, "display");
				DynamicTextureSpec spec = textures.get(texture);
				if (spec == null) continue;
				if (spec.width() > DynamicDisplay.MAX_IMAGE_SIZE || spec.height() > DynamicDisplay.MAX_IMAGE_SIZE) {
					ValidationProblems.report("Display image '" + texture + "' is " + spec.width() + "x"
							+ spec.height() + "; displays draw at most 128x128");
				}
			}
		}
		long pixels = 0;
		for (Map.Entry<String, DynamicTextureSpec> entry : textures.entrySet()) {
			if (entry.getKey() == null || !entry.getKey().matches(DynamicWidget.ID)) {
				throw new IllegalArgumentException("Screen texture id '" + entry.getKey() + "' is invalid");
			}
			if (entry.getValue() == null) throw new IllegalArgumentException("Screen texture '" + entry.getKey() + "' is null");
			pixels += (long) entry.getValue().width() * entry.getValue().height();
		}
		if (pixels > MAX_TEXTURE_PIXELS) {
			throw new IllegalArgumentException("Screen textures use " + pixels + " pixels; the budget is " + MAX_TEXTURE_PIXELS);
		}
		return this;
	}

	private void requireTexture(String id, String where) {
		if (!textures.containsKey(id)) {
			ValidationProblems.report(where + " names texture '" + id + "' that the spec does not declare "
					+ "(add .texture(\"" + id + "\", DynamicTextureSpec.fromPng(...)))");
		}
	}
}
