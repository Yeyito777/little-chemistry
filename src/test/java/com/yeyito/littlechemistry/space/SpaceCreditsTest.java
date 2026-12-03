package com.yeyito.littlechemistry.space;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpaceCreditsTest {
	@Test
	void knownInventorsComeFirstInDiscoveryOrderThenTheRarest() {
		List<SpaceCredits.Invention> chosen = SpaceCredits.select(List.of(
				new SpaceCredits.Candidate("Copper Plate", 0, null, 0),
				new SpaceCredits.Candidate("Star Forge", 3, null, 0),
				new SpaceCredits.Candidate("Glowberry Tincture", 1, "Alex", 200),
				new SpaceCredits.Candidate("Iron Press", 1, "Steve", 100),
				new SpaceCredits.Candidate(" ", 4, null, 0)));
		assertEquals(List.of("Iron Press", "Glowberry Tincture", "Star Forge", "Copper Plate"),
				chosen.stream().map(SpaceCredits.Invention::name).toList());
		assertEquals("Steve", chosen.get(0).inventor());
		assertNull(chosen.get(2).inventor());
	}

	@Test
	void selectionIsCapped() {
		List<SpaceCredits.Candidate> many = new ArrayList<>();
		for (int i = 0; i < 100; i++) many.add(new SpaceCredits.Candidate("Thing " + i, i % 5, null, 0));
		assertEquals(SpaceCredits.MAX_INVENTIONS, SpaceCredits.select(many).size());
	}

	@Test
	void creditsNameTheModTheAuthorAndEachInvention() {
		List<SpaceCredits.Line> lines = SpaceCredits.lines(List.of(
				new SpaceCredits.Invention("Iron Press", "Steve"),
				new SpaceCredits.Invention("Copper Plate", null)), 5);
		assertEquals(new SpaceCredits.Line(SpaceCredits.Style.TITLE, "Little Chemistry"), lines.get(0));
		assertEquals(new SpaceCredits.Line(SpaceCredits.Style.SUBTITLE, "by Yeyito"), lines.get(1));
		List<String> texts = lines.stream().map(SpaceCredits.Line::text).toList();
		assertTrue(texts.containsAll(List.of("Iron Press", "Steve", "Copper Plate", "and 3 more")));
		int press = texts.indexOf("Iron Press");
		assertEquals(SpaceCredits.Style.INVENTOR, lines.get(press + 1).style());
		assertEquals(SpaceCredits.Style.NAME, lines.get(texts.indexOf("Copper Plate")).style());
	}

	@Test
	void worldWithoutInventionsCreditsOnlyTheMod() {
		List<SpaceCredits.Line> lines = SpaceCredits.lines(List.of(), 0);
		assertEquals(2, lines.size());
		assertFalse(lines.stream().anyMatch(line -> line.style() == SpaceCredits.Style.HEADER));
	}
}
