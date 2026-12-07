package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class GenerationContractsTest {
	@org.junit.jupiter.api.BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void deliveredContractsHaveNoStrayLeadingTabs() {
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			contract.content().lines().forEach(line -> assertFalse(line.startsWith("\t"),
					contract.path() + " has a tab-indented line: " + line));
		}
		GenerationContracts.API_INDEX.lines().forEach(line -> assertFalse(line.startsWith("\t"), line));
	}

	@Test
	void generalBlockAssemblyGuidanceIsDeliveredOnlyByTheFocusedBlockContract() {
		String block = contract("reference/contracts/block.md");
		assertTrue(block.contains("DynamicBlockAssembly"));
		assertTrue(block.contains("same face-connected footprint"));
		assertTrue(block.contains("collision"));

		String initial = com.yeyito.littlechemistry.LittleChemistryHost.SYSTEM_PROMPT + GenerationRequest.fixed(
				DynamicContentType.BLOCK, null, "Wide Gate", 1, null).userPrompt();
		assertFalse(initial.contains("DynamicBlockAssembly"));
		assertFalse(initial.contains("face-connected footprint"));
	}

	@Test
	void recoverableSlotDefaultsRemainFocusedWithoutRemovingExplicitPolicyFreedom() {
		String workstation = contract("reference/contracts/workstation.md");
		assertTrue(workstation.contains("shorter constructor"));
		assertTrue(workstation.contains("remain extractable"));
		assertTrue(workstation.contains("full boolean constructor"));
		assertTrue(workstation.contains("intentional permanent slot rule"));
		assertFalse(com.yeyito.littlechemistry.LittleChemistryHost.SYSTEM_PROMPT.contains("allowPlayerExtract"));
	}

	@Test
	void itemIdentityAndHopperSidesAreTaughtInTheContractsThatNeedThem() {
		for (String path : List.of("reference/contracts/item.md", "reference/contracts/block.md",
				"reference/contracts/storage.md")) {
			assertTrue(contract(path).contains("DynamicContentObjects.sameItem(a, b)"), path);
		}
		String workstation = contract("reference/contracts/workstation.md");
		assertTrue(workstation.contains("WorkstationAutomationBehavior"));
		assertTrue(workstation.contains("never let a hopper below drain inputs or fuel"));
		assertFalse(com.yeyito.littlechemistry.LittleChemistryHost.SYSTEM_PROMPT.contains("sameItem"));
	}

	@Test
	void fluidCapabilitySelectsTheFluidContractAndKeepsItOutOfTheSystemPrompt() {
		GenerationRequest request = GenerationRequest.fixed(DynamicContentType.ITEM, null, "Molten Iron Bucket", 1, null);
		assertEquals("reference/contracts/fluid.md", GenerationContracts.contractForResult(request,
				"{\"kind\":\"item\",\"capability\":\"fluid\"}").path());
		String fluid = contract("reference/contracts/fluid.md");
		assertTrue(fluid.contains("DynamicFluidSpec"));
		assertFalse(com.yeyito.littlechemistry.LittleChemistryHost.SYSTEM_PROMPT.contains("DynamicFluidSpec"));
	}

	@Test
	void enchantmentCapabilitySelectsTheEnchantmentContractAndKeepsItOutOfTheSystemPrompt() {
		GenerationRequest request = GenerationRequest.fixed(DynamicContentType.ITEM, null, "Tome of Magnetism", 1, null);
		assertEquals("reference/contracts/enchantment.md", GenerationContracts.contractForResult(request,
				"{\"kind\":\"item\",\"capability\":\"enchantment\"}").path());
		String enchantment = contract("reference/contracts/enchantment.md");
		assertTrue(enchantment.contains("DynamicEnchantmentSpec"));
		assertTrue(enchantment.contains("EnchantmentTickBehavior"));
		assertFalse(com.yeyito.littlechemistry.LittleChemistryHost.SYSTEM_PROMPT.contains("DynamicEnchantmentSpec"));
	}

	@Test
	void playerFormsLiveInTheirOwnContractWithItsSignatures() {
		String players = contract(GenerationContracts.PLAYERS_CONTRACT_PATH);
		assertTrue(players.contains("DynamicPlayerForms.grant"));
		assertTrue(players.contains("withAddOns"));
		assertTrue(GenerationContracts.API_INDEX.contains("players.md"));
		assertFalse(com.yeyito.littlechemistry.LittleChemistryHost.SYSTEM_PROMPT.contains("DynamicPlayerForm"));
		String digest = ApiDigest.players();
		assertTrue(digest.contains("DynamicPlayerPose"), digest);
		assertTrue(digest.contains("grant("), digest);
		assertFalse(ApiDigest.forResult("item", "ordinary", DynamicContentType.ITEM).contains("record DynamicPlayerPose"));
	}

	@Test
	void everyContractIsReachableFromTheApiIndexAndNoReferenceIsStale() {
		java.util.Map<String, String> byFile = new java.util.LinkedHashMap<>();
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			byFile.put(contract.path().substring(contract.path().lastIndexOf('/') + 1), contract.content());
		}
		java.util.regex.Pattern mention = java.util.regex.Pattern.compile("\\b([a-z][a-z0-9-]*\\.md)\\b");
		java.util.Set<String> reached = new java.util.LinkedHashSet<>();
		java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>();
		queue.add(GenerationContracts.API_INDEX);
		while (!queue.isEmpty()) {
			java.util.regex.Matcher matcher = mention.matcher(queue.poll());
			while (matcher.find()) {
				String file = matcher.group(1);
				if (file.equals("API.md") || file.equals("README.md") || file.equals("TRAITS.md")) continue;
				assertTrue(byFile.containsKey(file), "A contract mentions " + file + ", which is not delivered");
				if (reached.add(file)) queue.add(byFile.get(file));
			}
		}
		java.util.Set<String> missing = new java.util.TreeSet<>(byFile.keySet());
		missing.removeAll(reached);
		missing.remove("rejection.md"); // the contract tool hands it out for a rejection result; nothing links to it
		assertEquals(java.util.Set.of(), missing, "Contracts no document or the API index leads to");
	}

	@Test
	void documentedLimitsMatchTheCode() {
		String block = flat(contract("reference/contracts/block.md"));
		assertTrue(block.contains("up to " + com.yeyito.littlechemistry.content.DynamicBlockModel.MAX_ELEMENTS
				+ " elements and " + com.yeyito.littlechemistry.content.DynamicBlockModel.MAX_TEXTURES + " textures"), block);
		String index = flat(GenerationContracts.API_INDEX);
		int side = com.yeyito.littlechemistry.content.DynamicTextureSpec.MAX_DIMENSION;
		assertTrue(index.contains(com.yeyito.littlechemistry.content.DynamicTextureSpec.MAX_COLORS + " colours and "
				+ side + "x" + side + " pixels"), index);
		assertTrue(index.contains(String.format(java.util.Locale.ROOT, "%,d-pixel budget",
				WorkspaceGenerationVerifier.MAX_MODEL_TEXTURE_PIXELS)), index);
		String rig = flat(contract("reference/contracts/block-rig.md"));
		assertTrue(rig.contains("Up to " + com.yeyito.littlechemistry.content.DynamicRig.MAX_STATES + " states"), rig);
		assertTrue(rig.contains(com.yeyito.littlechemistry.content.DynamicBlockRig.MAX_BONES + " bones, "
				+ com.yeyito.littlechemistry.content.DynamicBlockRig.MAX_CUBES + " cubes"), rig);
		String entity = flat(contract("reference/contracts/entity.md"));
		assertTrue(entity.contains(com.yeyito.littlechemistry.content.DynamicRig.MAX_BONES + " bones, "
				+ com.yeyito.littlechemistry.content.DynamicRig.MAX_CUBES + " cubes"), entity);
		assertTrue(entity.contains(com.yeyito.littlechemistry.content.DynamicRig.MAX_STATES + " states"), entity);
		String connections = flat(contract("reference/contracts/connections.md"));
		assertTrue(connections.contains("up to " + com.yeyito.littlechemistry.transport.DynamicBlockConnections.MAX_PART_ELEMENTS
				+ " elements each, " + com.yeyito.littlechemistry.transport.DynamicBlockConnections.MAX_STRAIGHT_ELEMENTS
				+ " for `straight`"), connections);
		String worldgen = flat(contract("reference/contracts/worldgen.md"));
		assertTrue(worldgen.contains("up to " + com.yeyito.littlechemistry.worldgen.PlacedBlockCost.MAX_BAKED_ELEMENTS_PER_CHUNK
				+ " model elements per chunk (at most "
				+ (int) com.yeyito.littlechemistry.worldgen.PlacedBlockCost.MAX_BAKED_BLOCKS_PER_CHUNK + " blocks"), worldgen);
		assertTrue(worldgen.contains("stay at " + (int) com.yeyito.littlechemistry.worldgen.PlacedBlockCost
				.MAX_PER_FRAME_BLOCKS_PER_CHUNK + " per chunk and "
				+ com.yeyito.littlechemistry.worldgen.PlacedBlockCost.MAX_PER_FRAME_STRUCTURE_BLOCKS + " per structure"), worldgen);
		assertTrue(worldgen.contains("(" + com.yeyito.littlechemistry.worldgen.PlacedBlockCost.MAX_STRUCTURE_BLOCKS
				+ " of them generated"), worldgen);
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			assertFalse(contract.content().contains("up to 3 blocks per chunk"), contract.path());
		}
	}

	@Test
	void connectionTraitRulesUseTheSharedTraitVocabulary() {
		String connections = contract("reference/contracts/connections.md");
		assertTrue(connections.contains("any neighbour with that shared trait"), connections);
		assertTrue(connections.contains("traits.md"), connections);
		assertFalse(connections.contains(".traits(\""), connections);
	}

	@Test
	void blockCallbacksLearnLiveOf() {
		assertTrue(contract("reference/contracts/block.md").contains("Live.of(definition)"));
		assertTrue(contract(GenerationContracts.LIVE_CONTRACT_PATH).contains("Live.of(definition)"));
	}

	private static String flat(String text) {
		return text.replaceAll("\\s+", " ");
	}

	private static String contract(String path) {
		return GenerationContracts.documents().stream()
				.filter(contract -> contract.path().equals(path))
				.findFirst().orElseThrow().content();
	}
}
