package com.yeyito.littlechemistry.ladder;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Tooltip sentences for the ladder's blocks, word-wrapped like the realism descriptions so none runs off screen. */
final class TooltipText {
	static final int LINE_LENGTH = 40;

	private TooltipText() {
	}

	static void add(Consumer<Component> builder, String text, ChatFormatting style) {
		for (String line : wrap(text, LINE_LENGTH)) builder.accept(Component.literal(line).withStyle(style));
	}

	/** Greedy word wrap; a word longer than the line stands alone. */
	static List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.trim().split("\\s+")) {
			if (word.isEmpty()) continue;
			if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
				lines.add(line.toString());
				line.setLength(0);
			}
			if (!line.isEmpty()) line.append(' ');
			line.append(word);
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}
}
