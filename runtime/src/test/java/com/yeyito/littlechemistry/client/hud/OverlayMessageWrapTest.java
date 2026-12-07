package com.yeyito.littlechemistry.client.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OverlayMessageWrapTest {
	@Test
	void linesAreCappedAtAChatLineAndKeepAMarginOnNarrowScreens() {
		assertEquals(320, OverlayMessageWrap.maxWidth(1000));
		assertEquals(280, OverlayMessageWrap.maxWidth(320));
		assertEquals(80, OverlayMessageWrap.maxWidth(60));
	}

	@Test
	void theLastLineKeepsVanillasPlaceAndEarlierOnesStackAbove() {
		assertEquals(-4, OverlayMessageWrap.lineY(-4, 2, 3));
		assertEquals(-14, OverlayMessageWrap.lineY(-4, 1, 3));
		assertEquals(-24, OverlayMessageWrap.lineY(-4, 0, 3));
	}
}
