package com.yeyito.littlechemistry.ability.binds;

import java.util.Locale;

/**
 * One ability key binding: an input (a key or mouse button, by its stable Minecraft name such as
 * {@code key.keyboard.z} or {@code key.mouse.4}; empty = unbound) plus required modifiers. A press matches when its
 * input is the same and every required modifier is held; extra held modifiers do not stop a match (sneaking with Shift
 * still fires a plain Z), but a more specific binding wins over a plainer one on the same input.
 */
public record AbilityBind(String input, int modifiers) {
	public static final int SHIFT = 1;
	public static final int CTRL = 2;
	public static final int ALT = 4;
	public static final int ALL_MODIFIERS = SHIFT | CTRL | ALT;
	public static final AbilityBind UNBOUND = new AbilityBind("", 0);

	public AbilityBind {
		input = input == null ? "" : input.strip();
		modifiers = input.isEmpty() ? 0 : modifiers & ALL_MODIFIERS;
	}

	public static AbilityBind of(String input) {
		return new AbilityBind(input, 0);
	}

	public boolean unbound() {
		return input.isEmpty();
	}

	/** Whether pressing {@code pressed} with {@code held} modifiers triggers this binding. */
	public boolean matches(String pressed, int held) {
		return !unbound() && input.equals(pressed) && (modifiers & ~held) == 0;
	}

	/** How many modifiers it requires: the more, the more specific. */
	public int specificity() {
		return Integer.bitCount(modifiers);
	}

	/** Saved form: {@code shift+ctrl+alt+<input>}, or {@code none}. */
	public String serialize() {
		if (unbound()) return "none";
		StringBuilder text = new StringBuilder();
		if ((modifiers & SHIFT) != 0) text.append("shift+");
		if ((modifiers & CTRL) != 0) text.append("ctrl+");
		if ((modifiers & ALT) != 0) text.append("alt+");
		return text.append(input).toString();
	}

	/** Parses {@link #serialize()}'s form; null for anything else. */
	public static AbilityBind parse(String text) {
		if (text == null) return null;
		String rest = text.strip();
		if (rest.equals("none")) return UNBOUND;
		int modifiers = 0;
		while (true) {
			String lower = rest.toLowerCase(Locale.ROOT);
			if (lower.startsWith("shift+")) modifiers |= SHIFT;
			else if (lower.startsWith("ctrl+")) modifiers |= CTRL;
			else if (lower.startsWith("alt+")) modifiers |= ALT;
			else break;
			rest = rest.substring(rest.indexOf('+') + 1);
		}
		if (!rest.startsWith("key.") || rest.contains("+") || rest.contains(" ")) return null;
		return new AbilityBind(rest, modifiers);
	}

	/** Modifier prefix for labels: {@code Shift + Ctrl + }. */
	public String modifierPrefix(boolean shortForm) {
		StringBuilder text = new StringBuilder();
		if ((modifiers & SHIFT) != 0) text.append(shortForm ? "⇧" : "Shift + ");
		if ((modifiers & CTRL) != 0) text.append(shortForm ? "^" : "Ctrl + ");
		if ((modifiers & ALT) != 0) text.append(shortForm ? "⌥" : "Alt + ");
		return text.toString();
	}
}
