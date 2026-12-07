package com.yeyito.littlechemistry.progression.client;

import com.yeyito.littlechemistry.network.PersonalQuestsPayload;
import com.yeyito.littlechemistry.network.QuestStatePayload;
import com.yeyito.littlechemistry.progression.PersonalQuest;
import net.minecraft.client.Minecraft;

import java.util.LinkedHashMap;
import java.util.Map;

/** The local player's quest log as last synced by the server. */
public final class QuestClientState {
	private static volatile Map<String, QuestStatePayload.Entry> quests = Map.of();
	private static volatile Map<String, PersonalQuest> personal = Map.of();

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

	static void acceptPersonal(PersonalQuestsPayload payload) {
		Map<String, PersonalQuest> next = new LinkedHashMap<>();
		for (PersonalQuestsPayload.Entry entry : payload.quests()) {
			try {
				next.put(entry.key(), PersonalQuest.fromJson(entry.json()));
			} catch (RuntimeException unreadable) {
				// A quest this client cannot read is left out of the log.
			}
		}
		personal = next;
	}

	/** The player's own quests (given at runtime, e.g. by villagers), by quest key. */
	public static Map<String, PersonalQuest> personal() {
		return personal;
	}

	public static Map<String, QuestStatePayload.Entry> quests() {
		return quests;
	}

	static void reset() {
		quests = Map.of();
		personal = Map.of();
	}
}
