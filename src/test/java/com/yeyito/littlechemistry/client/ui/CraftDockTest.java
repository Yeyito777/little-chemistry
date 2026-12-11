package com.yeyito.littlechemistry.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftDockTest {
	@Test
	void finishedVerdictGoesStaleWhenItsGridChanges() {
		assertTrue(CraftDock.staleAfter("1=stick;", "1=;", CraftPanel.VerdictState.REFUSED));
		assertTrue(CraftDock.staleAfter("1=stick;", "1=;", CraftPanel.VerdictState.GRANTED), "result taken");
		assertTrue(CraftDock.staleAfter("1=stick;", "1=plank;", CraftPanel.VerdictState.FAILED));
		assertFalse(CraftDock.staleAfter("1=stick;", "1=stick;", CraftPanel.VerdictState.REFUSED), "same grid");
		assertFalse(CraftDock.staleAfter(null, "1=stick;", CraftPanel.VerdictState.REFUSED), "first look");
	}

	@Test
	void workInProgressNeverGoesStale() {
		assertFalse(CraftDock.staleAfter("1=stick;", "1=;", CraftPanel.VerdictState.JUDGING));
		assertFalse(CraftDock.staleAfter("1=stick;", "1=;", CraftPanel.VerdictState.BUILDING));
	}
}
