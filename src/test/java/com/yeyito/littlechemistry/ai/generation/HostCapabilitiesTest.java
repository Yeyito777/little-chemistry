package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.LittleChemistryHost;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.GenerationProfile;
import com.yeyito.littlechemistry.host.HostSpec;
import com.yeyito.littlechemistry.host.LcRuntime;
import com.yeyito.littlechemistry.host.RuntimeHost;
import com.yeyito.littlechemistry.host.TestHosts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostCapabilitiesTest {
	private static final HostSpec PROBE = HostSpec.builder("rtprobe").displayName("Runtime Probe")
			.capabilities(Capability.BLOCK, Capability.PLAIN_BLOCK, Capability.REALM, Capability.LEVEL_GENERATOR)
			.generation(GenerationProfile.builder()
					.contract("probe-levels.md", "every level this game asks for", "# Probe levels\nAlways add an exit.\n")
					.requestNote("Probe note: keep it grey.")
					.build())
			.build();

	@org.junit.jupiter.api.BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@AfterEach
	void forgetHosts() {
		TestHosts.reset();
	}

	private static String golden(String name) throws IOException {
		try (InputStream in = HostCapabilitiesTest.class.getResourceAsStream("/golden/" + name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** The engine's index without the lines of npc.md and quests.md: what Little Chemistry's jobs read. */
	private static String littleChemistryIndex() {
		StringBuilder index = new StringBuilder();
		for (String line : GenerationContracts.API_INDEX.split("(?<=\n)")) {
			if (!line.startsWith("- `npc.md`") && !line.startsWith("- `quests.md`")) index.append(line);
		}
		return index.toString();
	}

	@Test
	void engineApiIndexIsUnchangedAndLittleChemistrysLacksOnlyNpcsAndQuests() throws IOException {
		assertEquals(golden("API_INDEX_HEAD.txt") + CapabilityMap.indexLines(), GenerationContracts.API_INDEX);
		RuntimeHost lc = TestHosts.register(LittleChemistryHost.spec());
		String index = HostCapabilities.apiIndex(lc);
		assertEquals(littleChemistryIndex(), index);
		assertEquals(GenerationContracts.API_INDEX.split("\n").length - 2, index.split("\n").length);
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			boolean left = contract.path().endsWith("/npc.md") || contract.path().endsWith("/quests.md");
			assertEquals(!left, HostCapabilities.offers(lc, contract.path()), contract.path());
		}
	}

	@Test
	void everyEngineContractBelongsToExactlyOneCapability() {
		Set<String> documents = new HashSet<>();
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			documents.add(contract.path().substring("reference/contracts/".length()));
		}
		Set<String> covered = new HashSet<>(Set.of("rejection.md"));
		for (Capability capability : Capability.values()) {
			for (String file : capability.contracts()) {
				assertTrue(covered.add(file), "two capabilities name " + file);
				assertTrue(documents.contains(file), capability + " names a missing contract " + file);
			}
		}
		assertEquals(documents, covered);
		for (CapabilityMap.Capability optional : CapabilityMap.capabilities()) {
			assertTrue(covered.contains(optional.contract()), optional.contract());
		}
	}

	@Test
	void restrictedHostJobSeesOnlyItsContractsAndItsOwn(@TempDir Path world) throws IOException {
		TestHosts.register(PROBE);
		GenerationRequest request = GenerationRequest.fixed(DynamicContentType.BLOCK, null, "Grey Panel", 1, null)
				.forHost("rtprobe", "a dull ceiling panel");
		try (GenerationWorkspace job = GenerationWorkspace.open(world, request)) {
			Path contracts = job.root().resolve("reference/contracts");
			Set<String> files = new HashSet<>();
			try (var listing = Files.list(contracts)) {
				listing.forEach(path -> files.add(path.getFileName().toString()));
			}
			assertEquals(Set.of("block.md", "plain-blocks.md", "dimension.md",
					"levelgen.md", "rejection.md", "probe-levels.md"), files);
			assertEquals("# Probe levels\nAlways add an exit.\n", Files.readString(contracts.resolve("probe-levels.md")));
			String api = Files.readString(job.root().resolve("reference/API.md"));
			assertTrue(api.contains("`block.md`"));
			assertTrue(api.contains("- `probe-levels.md`: every level this game asks for"));
			assertTrue(api.contains("- `levelgen.md`:"));
			assertFalse(api.contains("live.md"));
			assertTrue(api.contains("Kinds (`contract` returns yours): `block.md`. Optional ones"), api);
			JsonObject encoded = GenerationWorkspace.encodeRequest(request);
			assertEquals("rtprobe", encoded.get("host").getAsString());
			assertEquals("a dull ceiling panel", encoded.get("brief").getAsString());
			assertEquals("block", encoded.get("allowedKinds").getAsString());
			assertEquals("ordinary", encoded.get("allowedCapabilities").getAsString());
		}
	}

	@Test
	void littleChemistryJobReferenceNeverMentionsQuestsOrTalkingNpcs(@TempDir Path world) throws IOException {
		TestHosts.register(LittleChemistryHost.spec());
		GenerationRequest request = GenerationRequest.fixed(DynamicContentType.BLOCK, null, "Grey Panel", 1, null);
		try (GenerationWorkspace job = GenerationWorkspace.open(world, request)) {
			assertEquals(littleChemistryIndex(), Files.readString(job.root().resolve("reference/API.md")));
			Path contracts = job.root().resolve("reference/contracts");
			try (var listing = Files.list(contracts)) {
				List<Path> files = listing.toList();
				assertEquals(GenerationContracts.documents().size() - 2, files.size());
				for (Path file : files) {
					String text = Files.readString(file);
					assertFalse(text.matches("(?s).*\\b[Qq]uests?\\b.*"), file + " mentions quests");
					assertFalse(text.contains("npc.md") || text.contains("DynamicNpc")
							|| text.matches("(?s).*\\[\\[[a-z0-9-]+\\.md:.*"), file.toString());
				}
			}
			// Engine contracts match the engine's text with only the quest/NPC parts gone.
			String entity = Files.readString(contracts.resolve("entity.md"));
			assertTrue(entity.contains("Swimming and flying styles, bosses, pets"));
			assertFalse(entity.contains("talk to"));
			assertTrue(Files.readString(contracts.resolve("progression.md")).contains("DynamicAdvancement"));
			// Classes that only serve NPCs or quests are not in its class index, and class_source does not show them.
			String classes = Files.readString(job.root().resolve("reference/classes/INDEX.txt"));
			assertTrue(classes.contains("\tcom.yeyito.littlechemistry.progression.DynamicAdvancement\n"));
			assertFalse(classes.contains("com.yeyito.littlechemistry.npc."));
			assertFalse(classes.contains("DynamicQuest") || classes.contains("QuestsContract") || classes.contains("NpcContract"));
			job.materializeReference("reference/classes/com/yeyito/littlechemistry/npc/DynamicNpcSpec.java");
			assertFalse(Files.exists(job.root().resolve("reference/classes/com/yeyito/littlechemistry/npc/DynamicNpcSpec.java")));
			job.materializeReference("reference/classes/com/yeyito/littlechemistry/progression/DynamicLoot.java");
			assertTrue(Files.exists(job.root().resolve("reference/classes/com/yeyito/littlechemistry/progression/DynamicLoot.java")));
			JsonObject encoded = GenerationWorkspace.encodeRequest(request);
			assertFalse(encoded.has("host"));
			assertFalse(encoded.has("brief"));
			assertEquals("block, workstation", encoded.get("allowedKinds").getAsString());
			assertEquals("ordinary, storage, workstation", encoded.get("allowedCapabilities").getAsString());
		}
	}

	@Test
	void promptsNameTheHostItsBriefAndOnlyItsOptions() {
		TestHosts.register(PROBE);
		String prompt = GenerationRequest.fixed(DynamicContentType.BLOCK, null, "Grey Panel", 1, null)
				.forHost("rtprobe", "a dull ceiling panel").userPrompt();
		assertTrue(prompt.contains("named \"Grey Panel\" for Runtime Probe."));
		assertTrue(prompt.contains("a dull ceiling panel"));
		assertTrue(prompt.contains("Probe note: keep it grey."));
		assertTrue(prompt.contains("`{\"kind\":\"block\",\"capability\":\"ordinary\"}`"));
		assertFalse(prompt.contains("workstation"));
		assertFalse(prompt.contains("Little Chemistry"));

		TestHosts.register(LittleChemistryHost.spec());
		String lc = GenerationRequest.fixed(DynamicContentType.BLOCK, null, "Grey Panel", 1, null).userPrompt();
		assertTrue(lc.contains("named \"Grey Panel\" for Little Chemistry.\n\n"));
		assertTrue(lc.contains("`{\"kind\":\"block\",\"capability\":\"ordinary|storage\"}` or "));
		String item = GenerationRequest.fixed(DynamicContentType.ITEM, null, "Dust", 1, null).userPrompt();
		assertTrue(item.contains("\"capability\":\"ordinary|storage|projectile_weapon|fluid|enchantment\"}` to "));
	}

	@Test
	void selectionsAndSourcesOutsideTheHostAreRefused() {
		TestHosts.register(PROBE);
		GenerationRequest probe = GenerationRequest.fixed(DynamicContentType.BLOCK, null, "Grey Panel", 1, null)
				.forHost("rtprobe", "");
		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> WorkspaceGenerationVerifier.validateContractSelection(probe,
						"{\"kind\":\"workstation\",\"capability\":\"workstation\"}"));
		assertTrue(refused.getMessage().contains("Runtime Probe does not offer workstation/workstation"),
				refused.getMessage());
		assertEquals("block", WorkspaceGenerationVerifier.validateContractSelection(probe,
				"{\"kind\":\"block\",\"capability\":\"ordinary\"}").kind());
		String problem = HostCapabilities.sourceProblem(probe, "class X implements LiveFeature { DynamicSound.fromJson(); }");
		assertNotNull(problem);
		assertTrue(problem.contains("live (") && problem.contains("sounds ("), problem);
		assertNull(HostCapabilities.sourceProblem(probe, "DynamicDimensionSpec realm; withPlain(x)"));
		assertFalse(HostCapabilities.allowsType(LcRuntime.hostOrFallback("rtprobe"), DynamicContentType.ITEM));
		assertTrue(HostCapabilities.allowsType(LcRuntime.hostOrFallback("rtprobe"), DynamicContentType.BLOCK));

		GenerationRequest lc = GenerationRequest.fixed(DynamicContentType.BLOCK, null, "Grey Panel", 1, null);
		assertNull(HostCapabilities.sourceProblem(lc, "class X implements LiveFeature {}"));
		assertEquals("workstation", WorkspaceGenerationVerifier.validateContractSelection(lc,
				"{\"kind\":\"workstation\",\"capability\":\"workstation\"}").kind());
	}

	@Test
	void littleChemistryRefusesTalkingNpcsAndQuests() {
		TestHosts.register(LittleChemistryHost.spec());
		GenerationRequest lc = GenerationRequest.fixed(DynamicContentType.ENTITY, null, "Old Smith", 1, null);
		String npc = HostCapabilities.sourceProblem(lc, "builder.npc(DynamicNpcSpec.of(\"A\", \"b\", \"c\"));");
		assertNotNull(npc);
		assertTrue(npc.startsWith("Little Chemistry does not offer npc ("), npc);
		String quests = HostCapabilities.sourceProblem(lc, "Progression.startQuest(player, context.definition(), \"a\");");
		assertNotNull(quests);
		assertTrue(quests.contains("quests ("), quests);
		assertNull(HostCapabilities.sourceProblem(lc, "Progression.award(player, context.definition(), \"a\"); "
				+ "builder.progression(DynamicProgressionSpec.create()); String request = \"quest-free\";"));
		assertFalse(CapabilityMap.routing("a quest giver who talks", "entity", LcRuntime.hostOrFallback("little_chemistry")
				::allowsContract) instanceof String routing && (routing.contains("quests.md") || routing.contains("npc.md")));
	}

	@Test
	void routingNamesOnlyOfferedContracts() {
		String routing = CapabilityMap.routing("haunted maze portal radio", "block", "dimension.md"::equals);
		assertNotNull(routing);
		assertTrue(routing.contains("dimension.md"));
		assertFalse(routing.contains("sounds.md"));
		assertFalse(routing.contains("levelgen.md"));
		assertEquals(CapabilityMap.routing("haunted maze portal radio", "block"),
				CapabilityMap.routing("haunted maze portal radio", "block", contract -> true));
	}
}
