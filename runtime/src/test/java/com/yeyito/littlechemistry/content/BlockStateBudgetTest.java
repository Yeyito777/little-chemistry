package com.yeyito.littlechemistry.content;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockStateBudgetTest {
	@org.junit.jupiter.api.BeforeAll
	static void bootstrapMinecraftRegistries() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void writesWithinBudgetReturnTheNewCharacterTotal() {
		Map<String, String> state = new LinkedHashMap<>();
		assertEquals(8, DynamicBlockEntity.checkGeneratedStateWrite(state, 0, "fuel", "1000"));
		state.put("fuel", "1000");
		assertEquals(6, DynamicBlockEntity.checkGeneratedStateWrite(state, 8, "fuel", "10"));
		assertEquals(0, DynamicBlockEntity.checkGeneratedStateWrite(state, 8, "fuel", null));
	}

	@Test
	void valuesUpToTheOldLimitAndBeyondFit() {
		String value = "x".repeat(4_000);
		assertEquals(4_001, DynamicBlockEntity.checkGeneratedStateWrite(new LinkedHashMap<>(), 0, "a", value));
	}

	@Test
	void oversizedWritesFailWithTheNumbers() {
		String tooLong = "x".repeat(DynamicBlockEntity.MAX_GENERATED_STATE_VALUE_CHARS + 1);
		IllegalArgumentException value = assertThrows(IllegalArgumentException.class,
				() -> DynamicBlockEntity.checkGeneratedStateWrite(new LinkedHashMap<>(), 0, "log", tooLong));
		assertTrue(value.getMessage().contains("'log'") && value.getMessage().contains(Integer.toString(tooLong.length())),
				value.getMessage());

		Map<String, String> full = new LinkedHashMap<>();
		for (int index = 0; index < DynamicBlockEntity.MAX_GENERATED_STATE_KEYS; index++) full.put("k" + index, "1");
		int chars = DynamicBlockEntity.stateChars(full);
		IllegalArgumentException keys = assertThrows(IllegalArgumentException.class,
				() -> DynamicBlockEntity.checkGeneratedStateWrite(full, chars, "extra", "1"));
		assertTrue(keys.getMessage().contains("could not add 'extra'"), keys.getMessage());
		// Rewriting a key that exists is still allowed when the map is full.
		assertEquals(chars, DynamicBlockEntity.checkGeneratedStateWrite(full, chars, "k0", "2"));

		Map<String, String> big = new LinkedHashMap<>();
		String chunk = "y".repeat(DynamicBlockEntity.MAX_GENERATED_STATE_VALUE_CHARS - 2);
		int total = 0;
		for (int index = 0; total + chunk.length() + 2 <= DynamicBlockEntity.MAX_GENERATED_STATE_CHARS; index++) {
			big.put("b" + index, chunk);
			total = DynamicBlockEntity.stateChars(big);
		}
		int bigChars = total;
		assertThrows(IllegalArgumentException.class,
				() -> DynamicBlockEntity.checkGeneratedStateWrite(big, bigChars, "more", chunk));
		// Shrinking an over-budget map (an old save) is always allowed.
		assertTrue(DynamicBlockEntity.checkGeneratedStateWrite(big, bigChars + 50_000, "b0", "1") < bigChars + 50_000);
	}
}
