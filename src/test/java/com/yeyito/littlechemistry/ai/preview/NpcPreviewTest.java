package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.npc.DynamicNpcSpec;
import com.yeyito.littlechemistry.npc.DynamicNpcTrade;
import com.yeyito.littlechemistry.npc.NpcBrain;
import com.yeyito.littlechemistry.npc.NpcConversations;
import com.yeyito.littlechemistry.progression.DynamicObjective;
import com.yeyito.littlechemistry.progression.DynamicProgressionSpec;
import com.yeyito.littlechemistry.progression.DynamicQuest;
import com.yeyito.littlechemistry.progression.DynamicQuestStart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

	@Test
	void questGiverListsOnlyItsCodeStartedQuests(@TempDir Path directory) throws Exception {
		DynamicProgressionSpec progression = DynamicProgressionSpec.create()
				.quest(DynamicQuest.of("apprentice", "The Apprentice", "Bring four amethyst shards.")
						.startsWhen(DynamicQuestStart.CODE).objective(DynamicObjective.obtain("minecraft:amethyst_shard", 4)))
				.quest(DynamicQuest.of("journeyman", "Journeyman", "Place one.").requires("apprentice")
						.objective(DynamicObjective.place("self", 1)));
		List<NpcBrain.Quest> quests = NpcConversations.quests(progression);
		assertEquals(List.of(new NpcBrain.Quest("apprentice", "The Apprentice", "Bring four amethyst shards.")), quests);
		DynamicNpcSpec npc = DynamicNpcSpec.of("Mira", "quest-giving oracle", "The stars spoke of you.");
		NpcPreview.sheet(npc, quests, null).writePng(directory.resolve("npc.png"));
		String prompt = NpcPreview.promptFor(npc, quests);
		assertTrue(prompt.contains("{\"do\":\"quest\",\"quest\":\"<id>\"}"));
		assertTrue(prompt.contains("  - apprentice: The Apprentice (Bring four amethyst shards.)"));
		assertTrue(!prompt.contains("journeyman"));
	}
}
