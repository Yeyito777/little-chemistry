package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

final class DynamicBehaviorSourceCacheTest {
	@Test
	void repeatedLookupsOfOneStoredSourceReuseItsCapabilities() {
		String source = """
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.EntityTickBehavior {
				    public GeneratedBehaviorImpl() {}
				    @Override public void entityTick(com.yeyito.littlechemistry.behavior.DynamicGeneratedEntityContext c) {}
				}
				""" + "\n" + DynamicBehaviorSource.HELPER_MARKER + "helpers/x/Util.java\npackage helpers.x;\nclass Util {}\n";
		var first = DynamicBehaviorSource.capabilities(source);
		assertEquals(java.util.Set.of(DynamicBehaviorCapability.ENTITY_TICK), first);
		assertSame(first, DynamicBehaviorSource.capabilities(source));
		assertSame(first, DynamicBehaviorSource.capabilities(new String(source)));
	}
}
