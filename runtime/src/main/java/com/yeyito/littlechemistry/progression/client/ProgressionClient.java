package com.yeyito.littlechemistry.progression.client;

import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.LcRuntime;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.network.QuestStatePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/**
 * Client side of progression: invented-profession robes, plus the synced quest log and its key (default Y; U is the
 * recipe viewer) when a host offers quests.
 */
public final class ProgressionClient {
	private ProgressionClient() {
	}

	public static void initialize() {
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			QuestClientState.reset();
			InventedProfessionTextures.clear(client);
		});
		if (!LcRuntime.offers(Capability.QUESTS)) return;
		KeyMapping.Category category = KeyMapping.Category.register(Engine.id("progression"));
		KeyMapping questLog = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.little_chemistry.quest_log",
				com.yeyito.littlechemistry.client.LittleChemistryKeys.QUEST_LOG, category));
		ClientPlayNetworking.registerGlobalReceiver(QuestStatePayload.TYPE,
				(payload, context) -> QuestClientState.accept(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.PersonalQuestsPayload.TYPE,
				(payload, context) -> QuestClientState.acceptPersonal(payload));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (questLog.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) client.gui.setScreen(new QuestLogScreen(""));
			}
		});
	}
}
