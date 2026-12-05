package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.npc.DynamicNpcSpec;
import com.yeyito.littlechemistry.npc.DynamicNpcTrade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcPreviewTest {
	@Test
	void drawsCardAndChatMock(@TempDir Path directory) throws Exception {
		DynamicNpcSpec npc = DynamicNpcSpec.of("Mira", "quest-giving oracle", "The stars spoke of you.")
				.withPersonality("Calm.").withSpeakingStyle("Riddles.").withKnowledge("Fate.")
				.withTrade(DynamicNpcTrade.of("vision", "minecraft:amethyst_shard", 4, "minecraft:ender_eye", 1));
		PreviewImage image = NpcPreview.sheet(npc, null);
		assertTrue(image.width() == 1000 && image.height() > 400);
		image.writePng(directory.resolve("npc.png"));
		String prompt = NpcPreview.promptFor(npc);
		assertTrue(prompt.contains("You are Mira, quest-giving oracle"));
		assertTrue(prompt.contains("vision: 4 minecraft:amethyst_shard -> 1 minecraft:ender_eye"));
	}
}
