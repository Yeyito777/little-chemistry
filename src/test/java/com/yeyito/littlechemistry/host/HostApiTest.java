package com.yeyito.littlechemistry.host;

import com.yeyito.littlechemistry.LittleChemistryHost;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostApiTest {
	@AfterEach
	void forgetHosts() {
		TestHosts.reset();
	}

	static String golden(String name) throws IOException {
		try (InputStream in = HostApiTest.class.getResourceAsStream("/golden/" + name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** Owner rule: Little Chemistry's prompts moved into its host profile byte for byte (from the 6.4.1 jar). */
	@Test
	void littleChemistryPromptsAreUnchanged() throws IOException {
		assertEquals(golden("SYSTEM_PROMPT.txt"), LittleChemistryHost.SYSTEM_PROMPT);
		assertEquals(golden("FOLLOW_UP.txt"), LittleChemistryHost.FOLLOW_UP);
		HostSpec spec = LittleChemistryHost.spec();
		assertEquals(LittleChemistryHost.SYSTEM_PROMPT, spec.generation().systemPrompt());
		assertEquals(LittleChemistryHost.FOLLOW_UP, spec.generation().followUp());
		assertEquals(List.of(), spec.generation().contracts());
		assertEquals("", spec.generation().requestNote());
		assertEquals("little_chemistry", spec.namespace());
		assertEquals("little-chemistry", spec.exocortexApp());
		assertEquals("little-chemistry", spec.dataFolder());
		assertEquals("[Little Chemistry]", spec.chatPrefix());
		assertEquals("claude-opus-5-5", spec.model());
		assertEquals("high", spec.effort());
		// Little Chemistry has no talking NPCs and no quests (owner, Dec 11 2026).
		EnumSet<Capability> expected = EnumSet.allOf(Capability.class);
		expected.removeAll(List.of(Capability.NPC, Capability.QUESTS));
		assertEquals(expected, spec.capabilities());
		assertEquals(List.of("littlechemistry"), spec.commandRoots());
		// Op-only generate <type> "<name>" [brief] for real-AI test runs (manager, Dec 11 2026).
		assertTrue(spec.generateCommand());
	}

	@Test
	void specDefaultsAreNeutralAndDerivedFromTheNamespace() {
		HostSpec spec = HostSpec.builder("rt_probe").build();
		assertEquals("rt_probe", spec.modId());
		assertEquals("rt_probe", spec.displayName());
		assertEquals("[rt_probe]", spec.chatPrefix());
		assertEquals("rt-probe", spec.dataFolder());
		assertEquals("rt-probe", spec.exocortexApp());
		assertEquals(Capability.all(), spec.capabilities());
		assertEquals(GenerationProfile.ENGINE_SYSTEM_PROMPT, spec.generation().systemPrompt());
		assertFalse(spec.generation().systemPrompt().contains("Little Chemistry"));
		assertEquals(List.of(), spec.commandRoots());
		assertTrue(spec.generateCommand());
	}

	@Test
	void specRejectsBadValues() {
		assertThrows(IllegalArgumentException.class, () -> HostSpec.builder("Bad Space").build());
		assertThrows(IllegalArgumentException.class, () -> HostSpec.builder("ok").dataFolder("../up").build());
		assertThrows(IllegalArgumentException.class, () -> HostSpec.builder("ok").exocortexApp("Has Caps").build());
		assertThrows(IllegalArgumentException.class, () -> HostSpec.builder("ok").commandRoot("bad root").build());
		// A host contract may not shadow an engine contract.
		assertThrows(IllegalArgumentException.class, () -> HostSpec.builder("ok").generation(GenerationProfile.builder()
				.contract("live.md", "replaces live", "text").build()).build());
		assertThrows(IllegalArgumentException.class, () -> new HostContract("../x.md", "s", "c"));
	}

	@Test
	void registryRefusesDuplicateNamespacesAndAppsAndFallsBackForUnknownOnes() {
		RuntimeHost probe = TestHosts.register(HostSpec.builder("rtprobe").displayName("Probe")
				.capabilities(Capability.BLOCK, Capability.REALM, Capability.LEVEL_GENERATOR).build());
		assertSame(probe, LcRuntime.hostOrFallback("rtprobe"));
		assertSame(probe, LcRuntime.defaultHost());
		assertThrows(IllegalStateException.class, () -> TestHosts.register(HostSpec.builder("rtprobe").build()));
		assertThrows(IllegalStateException.class,
				() -> TestHosts.register(HostSpec.builder("other").exocortexApp("rtprobe").build()));
		RuntimeHost lc = TestHosts.register(LittleChemistryHost.spec());
		// Engine-wide messages speak for Little Chemistry whenever it is installed.
		assertSame(lc, LcRuntime.defaultHost());
		assertEquals("[Little Chemistry] ", LcRuntime.prefixText());
		RuntimeHost missing = LcRuntime.hostOrFallback("gone");
		assertTrue(missing.allowsEverything());
		assertFalse(LcRuntime.registered("gone"));
		assertEquals(List.of("rtprobe", "little_chemistry"),
				LcRuntime.hosts().stream().map(RuntimeHost::namespace).toList());
	}

	@Test
	void capabilitiesDecideResultsAndContracts() {
		RuntimeHost probe = TestHosts.register(HostSpec.builder("rtprobe")
				.capabilities(EnumSet.of(Capability.BLOCK, Capability.PLAIN_BLOCK, Capability.REALM)).build());
		assertTrue(probe.allowsResult("block:ordinary"));
		assertFalse(probe.allowsResult("block:storage"));
		assertFalse(probe.allowsResult("item:ordinary"));
		assertFalse(probe.allowsResult("existing"));
		assertTrue(probe.allowsContract("block.md"));
		assertTrue(probe.allowsContract("plain-blocks.md"));
		assertTrue(probe.allowsContract("dimension.md"));
		assertTrue(probe.allowsContract("rejection.md"));
		assertFalse(probe.allowsContract("live.md"));
		assertFalse(probe.allowsEverything());
	}
}
