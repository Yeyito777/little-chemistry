package com.yeyito.littlechemistry.ladder;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TooltipTextTest {
	@Test
	void longSentencesWrapToTheTooltipWidth() {
		String text = "A furnace firebox under a copper-wound drum. Feed it coal, charcoal or any furnace fuel by hand "
				+ "or hopper; it makes charge for copper cable.";
		List<String> lines = TooltipText.wrap(text, TooltipText.LINE_LENGTH);
		assertTrue(lines.size() > 1);
		for (String line : lines) assertTrue(line.length() <= TooltipText.LINE_LENGTH, line);
		assertEquals(text, String.join(" ", lines));
	}

	@Test
	void shortTextAndLongWordsStayWhole() {
		assertEquals(List.of("Tier 1"), TooltipText.wrap("Tier 1", 40));
		assertEquals(List.of("a", "bbbbbbbbbb", "c"), TooltipText.wrap("a bbbbbbbbbb c", 5));
	}
}
