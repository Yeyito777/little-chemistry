package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class GenerationContractsTest {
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

		String initial = ContentGenerationAgent.SYSTEM_PROMPT + GenerationRequest.fixed(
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
		assertFalse(ContentGenerationAgent.SYSTEM_PROMPT.contains("allowPlayerExtract"));
	}

	@Test
	void fluidCapabilitySelectsTheFluidContractAndKeepsItOutOfTheSystemPrompt() {
		GenerationRequest request = GenerationRequest.fixed(DynamicContentType.ITEM, null, "Molten Iron Bucket", 1, null);
		assertEquals("reference/contracts/fluid.md", GenerationContracts.contractForResult(request,
				"{\"kind\":\"item\",\"capability\":\"fluid\"}").path());
		String fluid = contract("reference/contracts/fluid.md");
		assertTrue(fluid.contains("DynamicFluidSpec"));
		assertFalse(ContentGenerationAgent.SYSTEM_PROMPT.contains("DynamicFluidSpec"));
	}

	@Test
	void enchantmentCapabilitySelectsTheEnchantmentContractAndKeepsItOutOfTheSystemPrompt() {
		GenerationRequest request = GenerationRequest.fixed(DynamicContentType.ITEM, null, "Tome of Magnetism", 1, null);
		assertEquals("reference/contracts/enchantment.md", GenerationContracts.contractForResult(request,
				"{\"kind\":\"item\",\"capability\":\"enchantment\"}").path());
		String enchantment = contract("reference/contracts/enchantment.md");
		assertTrue(enchantment.contains("DynamicEnchantmentSpec"));
		assertTrue(enchantment.contains("EnchantmentTickBehavior"));
		assertFalse(ContentGenerationAgent.SYSTEM_PROMPT.contains("DynamicEnchantmentSpec"));
	}

	@Test
	void playerFormsLiveInTheirOwnContractWithItsSignatures() {
		String players = contract(GenerationContracts.PLAYERS_CONTRACT_PATH);
		assertTrue(players.contains("DynamicPlayerForms.grant"));
		assertTrue(players.contains("withAddOns"));
		assertTrue(GenerationContracts.API_INDEX.contains("players.md"));
		assertFalse(ContentGenerationAgent.SYSTEM_PROMPT.contains("DynamicPlayerForm"));
		String digest = ApiDigest.players();
		assertTrue(digest.contains("DynamicPlayerPose"), digest);
		assertTrue(digest.contains("grant("), digest);
		assertFalse(ApiDigest.forResult("item", "ordinary", DynamicContentType.ITEM).contains("record DynamicPlayerPose"));
	}

	private static String contract(String path) {
		return GenerationContracts.documents().stream()
				.filter(contract -> contract.path().equals(path))
				.findFirst().orElseThrow().content();
	}
}
