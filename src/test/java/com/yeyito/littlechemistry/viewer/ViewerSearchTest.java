package com.yeyito.littlechemistry.viewer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ViewerSearchTest {
	private static final ViewerSearch.Entry IRON = new ViewerSearch.Entry("Iron Ingot", "minecraft", "Minecraft");
	private static final ViewerSearch.Entry BOOTS = new ViewerSearch.Entry("Springfeather Boots", "little_chemistry",
			"Little Chemistry", () -> "Legendary\nBounce higher with every jump");

	@Test
	void emptyQueryMatchesEverything() {
		assertTrue(ViewerSearch.matches("", IRON));
		assertTrue(ViewerSearch.matches("   ", BOOTS));
	}

	@Test
	void wordsMatchNameCaseInsensitivelyAndAllMustMatch() {
		assertTrue(ViewerSearch.matches("iron", IRON));
		assertTrue(ViewerSearch.matches("INGOT iron", IRON));
		assertFalse(ViewerSearch.matches("iron boots", IRON));
		assertTrue(ViewerSearch.matches("feather", BOOTS));
	}

	@Test
	void modFilterMatchesIdOrName() {
		assertTrue(ViewerSearch.matches("@little", BOOTS));
		assertTrue(ViewerSearch.matches("@little_chemistry", BOOTS));
		assertTrue(ViewerSearch.matches("@littlechem", BOOTS));
		assertFalse(ViewerSearch.matches("@little", IRON));
		assertTrue(ViewerSearch.matches("@minecraft iron", IRON));
		assertFalse(ViewerSearch.matches("@minecraft boots", BOOTS));
	}

	@Test
	void tooltipNegationAndAlternatives() {
		assertTrue(ViewerSearch.matches("#bounce", BOOTS));
		assertFalse(ViewerSearch.matches("#bounce", IRON));
		assertTrue(ViewerSearch.matches("-boots", IRON));
		assertFalse(ViewerSearch.matches("-boots", BOOTS));
		assertTrue(ViewerSearch.matches("diamond | iron", IRON));
		assertTrue(ViewerSearch.matches("diamond | @little", BOOTS));
		assertFalse(ViewerSearch.matches("diamond | gold", IRON));
	}
}
