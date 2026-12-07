package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

final class BehaviorSourceHashTest {
	@Test
	void hashIdentifiesTheNormalizedSourceVersion() {
		String source = "public final class GeneratedBehaviorImpl implements DynamicBehavior {}";
		assertEquals(DynamicBehaviorSource.sourceHash(source), DynamicBehaviorSource.sourceHash("\n" + source + "\n"));
		assertNotEquals(DynamicBehaviorSource.sourceHash(source), DynamicBehaviorSource.sourceHash(source + " "
				+ "// changed"));
		assertEquals(24, DynamicBehaviorSource.sourceHash(source).length());
	}
}
