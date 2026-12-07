package com.yeyito.littlechemistry.screen;

import java.util.ArrayList;
import java.util.List;

/**
 * A written book an item carries: using the item opens Minecraft's own book reader on these pages, and the tooltip shows
 * its author like any signed book. Pages are plain text (\n breaks lines, about 14 lines of 19 characters fit a page;
 * Minecraft's section-sign formatting codes such as §l bold and §4 dark red work).
 */
public record DynamicBook(String title, String author, List<String> pages) {
	public static final int MAX_PAGES = 64;
	public static final int MAX_PAGE_CHARS = 1_024;

	public DynamicBook {
		if (title == null || title.isBlank() || title.length() > 32) {
			throw new IllegalArgumentException("Book title must be 1-32 characters");
		}
		if (author == null || author.isBlank() || author.length() > 32) {
			throw new IllegalArgumentException("Book author must be 1-32 characters");
		}
		pages = pages == null ? List.of() : List.copyOf(pages);
		if (pages.isEmpty() || pages.size() > MAX_PAGES) {
			throw new IllegalArgumentException("A book needs 1-" + MAX_PAGES + " pages");
		}
		for (int index = 0; index < pages.size(); index++) {
			String page = pages.get(index);
			if (page == null || page.length() > MAX_PAGE_CHARS
					|| page.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n')) {
				throw new IllegalArgumentException("Book page " + (index + 1) + " must be at most " + MAX_PAGE_CHARS
						+ " characters without control characters");
			}
		}
	}

	public static DynamicBook of(String title, String author) {
		return new DynamicBook(title, author, List.of(""));
	}

	/** Appends a page (the first call replaces the empty starting page). */
	public DynamicBook page(String text) {
		List<String> next = new ArrayList<>(pages.size() == 1 && pages.getFirst().isEmpty() ? List.of() : pages);
		next.add(text);
		return new DynamicBook(title, author, next);
	}
}
