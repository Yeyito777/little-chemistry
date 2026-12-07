package com.yeyito.littlechemistry.trait;

import com.yeyito.littlechemistry.transport.DynamicBlockConnections;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConnectionTraitsTest {
	@org.junit.jupiter.api.BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static Map<String, DynamicTraitDefinition> builtIns() {
		Map<String, DynamicTraitDefinition> known = new LinkedHashMap<>();
		for (DynamicTraitDefinition definition : DynamicTraitRegistry.BUILT_IN) known.put(definition.name(), definition);
		return known;
	}

	@Test
	void olderConnectionTraitsBecomeSharedFlags() {
		DynamicBlockConnections old = DynamicBlockConnections.to("same", "trait:hedge").traits("hedge", "q", "metal");
		DynamicTraitSet declared = DynamicTraitSet.of("organic").with("metal", "iron");
		DynamicTraitSet merged = DynamicTraits.withConnectionTraits(declared, old);
		assertTrue(merged.has("hedge"));
		assertTrue(merged.has("organic"));
		assertEquals("iron", merged.raw("metal"), "a declared value wins over the old flag");
		assertFalse(merged.has("q"), "one-letter connection traits are not shared trait names");
		assertSame(declared, DynamicTraits.withConnectionTraits(declared, DynamicBlockConnections.to("same")));
		assertSame(declared, DynamicTraits.withConnectionTraits(declared, null));
	}

	@Test
	void foldingNeverOverflowsTheTraitLimit() {
		DynamicTraitSet full = DynamicTraitSet.EMPTY;
		for (int index = 0; index < DynamicTraitSet.MAX_TRAITS; index++) full = full.with("trait_" + index);
		DynamicTraitSet merged = DynamicTraits.withConnectionTraits(full,
				DynamicBlockConnections.to("same").traits("hedge"));
		assertEquals(DynamicTraitSet.MAX_TRAITS, merged.values().size());
	}

	@Test
	void traitRulesMustNameAKnownTrait() {
		List<String> problems = TraitVerification.connectionRuleProblems(
				List.of("same", "trait:magnetic", "trait:hedge", "trait:magnetc", "tag:minecraft:fences"), builtIns(),
				Set.of("hedge"));
		assertEquals(1, problems.size(), problems.toString());
		assertTrue(problems.getFirst().contains("trait:magnetc"), problems.getFirst());
		assertTrue(problems.getFirst().contains("magnetic"), problems.getFirst());
	}
}
