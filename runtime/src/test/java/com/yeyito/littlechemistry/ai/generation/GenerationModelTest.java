package com.yeyito.littlechemistry.ai.generation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GenerationModelTest {
	@Test
	void generationRunsOnOpusThroughExocortex() {
		assertEquals("claude-opus-5-5", GenerationModel.OPUS.modelId());
		assertEquals(GenerationModel.OPUS, GenerationModel.parse("opus"));
		assertThrows(IllegalArgumentException.class, () -> GenerationModel.parse("sol"));
	}
}
