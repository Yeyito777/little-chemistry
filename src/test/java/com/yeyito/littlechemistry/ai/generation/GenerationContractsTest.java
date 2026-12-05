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

	private static String contract(String path) {
		return GenerationContracts.documents().stream()
				.filter(contract -> contract.path().equals(path))
				.findFirst().orElseThrow().content();
	}
}
