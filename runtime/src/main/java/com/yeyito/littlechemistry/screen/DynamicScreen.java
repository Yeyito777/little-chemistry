package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * One generated GUI: a panel of {@link DynamicWidget}s the server keeps live while a player has it open. Open it with
 * {@code withOpenOnUse()} (using the item, the placed block, or the entity opens it, no code) or from any callback with
 * {@code Screens.open...}. Coordinates are GUI pixels; the player's inventory is drawn only when
 * {@code withPlayerInventory(x, y)} places it (162x76 pixels, needed to move items into slot widgets).
 */
public record DynamicScreen(
		String id,
		String title,
		int width,
		int height,
		int background,
		String backgroundTexture,
		int titleColor,
		int playerInventoryX,
		int playerInventoryY,
		boolean openOnUse,
		List<DynamicWidget> widgets
) {
	public static final int MIN_WIDTH = 64;
	public static final int MAX_WIDTH = 400;
	public static final int MIN_HEIGHT = 40;
	public static final int MAX_HEIGHT = 300;
	public static final int MAX_WIDGETS = 96;

	public DynamicScreen {
		if (id == null || !id.matches(DynamicWidget.ID)) {
			throw new IllegalArgumentException("Screen id '" + id + "' is invalid; use " + DynamicWidget.ID);
		}
		String where = "Screen '" + id + "'";
		if (title == null) title = "";
		if (title.length() > 64 || title.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException(where + " title must be at most 64 characters on one line");
		}
		if (width < MIN_WIDTH || width > MAX_WIDTH || height < MIN_HEIGHT || height > MAX_HEIGHT) {
			throw new IllegalArgumentException(where + " size must be " + MIN_WIDTH + "-" + MAX_WIDTH + " x "
					+ MIN_HEIGHT + "-" + MAX_HEIGHT + " GUI pixels");
		}
		if (backgroundTexture != null && !backgroundTexture.matches(DynamicWidget.ID)) {
			throw new IllegalArgumentException(where + " background texture must be a texture id");
		}
		if (playerInventoryX >= 0 || playerInventoryY >= 0) {
			if (playerInventoryX < 0 || playerInventoryY < 0 || playerInventoryX + 162 > width
					|| playerInventoryY + 76 > height) {
				throw new IllegalArgumentException(where + " player inventory (162x76) must fit inside the screen");
			}
		}
		widgets = widgets == null ? List.of() : List.copyOf(widgets);
		if (widgets.size() > MAX_WIDGETS) throw new IllegalArgumentException(where + " has more than " + MAX_WIDGETS + " widgets");
	}

	/** Cross-widget checks (ids, slots, tabs, fit), run once the screen is complete by {@link DynamicScreenSpec#validate}. */
	void validateWidgets() {
		String where = "Screen '" + id + "'";
		HashSet<String> ids = new HashSet<>();
		HashSet<String> tabs = new HashSet<>();
		HashSet<Integer> slots = new HashSet<>();
		for (DynamicWidget widget : widgets) {
			if (widget.id() != null && !ids.add(widget.id())) {
				ValidationProblems.report(where + " has two widgets with id '" + widget.id() + "'");
			}
			if (widget.kind() == DynamicWidget.Kind.TABS) {
				for (String option : widget.options()) tabs.add(option.substring(0, option.indexOf(':')));
			}
			if (widget.kind() == DynamicWidget.Kind.SLOT && !slots.add(widget.slot())) {
				ValidationProblems.report(where + " shows host slot " + widget.slot() + " twice");
			}
			int w = widget.effectiveWidth();
			int h = widget.effectiveHeight();
			if (widget.kind() != DynamicWidget.Kind.LABEL && widget.kind() != DynamicWidget.Kind.TABS
					&& widget.kind() != DynamicWidget.Kind.TOGGLE
					&& (widget.x() + w > width || widget.y() + h > height)) {
				ValidationProblems.report(where + " widget " + describe(widget) + " (" + widget.x() + ","
						+ widget.y() + " " + w + "x" + h + ") does not fit inside " + width + "x" + height);
			}
			if (widget.x() >= width || widget.y() >= height) {
				ValidationProblems.report(where + " widget " + describe(widget) + " starts outside the screen");
			}
		}
		for (DynamicWidget widget : widgets) {
			if (widget.tab() != null && !tabs.contains(widget.tab())) {
				ValidationProblems.report(where + " widget " + describe(widget) + " names tab '" + widget.tab()
						+ "' that no tabs widget declares");
			}
		}
	}

	static String describe(DynamicWidget widget) {
		return widget.id() != null ? "'" + widget.id() + "'" : widget.kind().serializedName() + " at " + widget.x() + ","
				+ widget.y();
	}

	/** A screen of {@code width}x{@code height} GUI pixels with the vanilla light-grey background. */
	public static DynamicScreen of(String id, String title, int width, int height) {
		return new DynamicScreen(id, title, width, height, 0xFFC6C6C6, null, 0xFF404040, -1, -1, false, List.of());
	}

	public DynamicScreen widget(DynamicWidget widget) {
		List<DynamicWidget> next = new ArrayList<>(widgets);
		next.add(widget);
		return new DynamicScreen(id, title, width, height, background, backgroundTexture, titleColor, playerInventoryX,
				playerInventoryY, openOnUse, next);
	}

	public DynamicScreen widgets(DynamicWidget... more) {
		DynamicScreen screen = this;
		for (DynamicWidget widget : more) screen = screen.widget(widget);
		return screen;
	}

	/** Using the item, the placed block, or the entity opens this screen (one screen per content may). */
	public DynamicScreen withOpenOnUse() {
		return new DynamicScreen(id, title, width, height, background, backgroundTexture, titleColor, playerInventoryX,
				playerInventoryY, true, widgets);
	}

	public DynamicScreen withBackground(int argb) {
		return new DynamicScreen(id, title, width, height, argb, backgroundTexture, titleColor, playerInventoryX,
				playerInventoryY, openOnUse, widgets);
	}

	/** A texture id (declared on the spec) stretched over the whole screen. */
	public DynamicScreen withBackgroundTexture(String texture) {
		return new DynamicScreen(id, title, width, height, background, texture, titleColor, playerInventoryX,
				playerInventoryY, openOnUse, widgets);
	}

	public DynamicScreen withTitleColor(int argb) {
		return new DynamicScreen(id, title, width, height, background, backgroundTexture, argb, playerInventoryX,
				playerInventoryY, openOnUse, widgets);
	}

	public DynamicScreen withPlayerInventory(int x, int y) {
		return new DynamicScreen(id, title, width, height, background, backgroundTexture, titleColor, x, y, openOnUse,
				widgets);
	}

	public boolean showsPlayerInventory() {
		return playerInventoryX >= 0;
	}

	public boolean hasSlots() {
		return widgets.stream().anyMatch(widget -> widget.kind() == DynamicWidget.Kind.SLOT);
	}

	/** Every distinct binding read by this screen, in widget order (the sync index order). */
	public List<String> bindings() {
		java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
		for (DynamicWidget widget : widgets) found.addAll(widget.bindings());
		return List.copyOf(found);
	}

	public DynamicWidget findWidget(String widgetId) {
		for (DynamicWidget widget : widgets) if (widgetId.equals(widget.id())) return widget;
		return null;
	}
}
