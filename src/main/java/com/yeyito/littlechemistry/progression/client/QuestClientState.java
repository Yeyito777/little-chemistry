package com.yeyito.littlechemistry.progression.client;

import com.yeyito.littlechemistry.network.QuestStatePayload;
import net.minecraft.client.Minecraft;

import java.util.LinkedHashMap;
import java.util.Map;

/** The local player's quest log as last synced by the server. */
public final class QuestClientState {
	private static volatile Map<String, QuestStatePayload.Entry> quests = Map.of();

	private QuestClientState() {
	}

	static void accept(QuestStatePayload payload) {
		Map<String, QuestStatePayload.Entry> next = new LinkedHashMap<>();
		for (QuestStatePayload.Entry entry : payload.quests()) next.put(entry.key(), entry);
		quests = next;
		Minecraft client = Minecraft.getInstance();
		if (payload.open()) client.gui.setScreen(new QuestLogScreen(payload.focus()));
		else if (client.gui.screen() instanceof QuestLogScreen screen) screen.refresh();
	}

	public static Map<String, QuestStatePayload.Entry> quests() {
		return quests;
	}

	static void reset() {
		quests = Map.of();
	}
}
