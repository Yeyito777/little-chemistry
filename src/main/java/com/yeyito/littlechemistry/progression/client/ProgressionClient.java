package com.yeyito.littlechemistry.progression.client;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.network.QuestStatePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Client side of progression: the synced quest log, its key (default Y; U is the recipe viewer), and invented-profession robes. */
public final class ProgressionClient {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(LittleChemistry.id("progression"));
	public static final KeyMapping QUEST_LOG = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.little_chemistry.quest_log", com.yeyito.littlechemistry.client.LittleChemistryKeys.QUEST_LOG, CATEGORY));

	private ProgressionClient() {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(QuestStatePayload.TYPE,
				(payload, context) -> QuestClientState.accept(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.PersonalQuestsPayload.TYPE,
				(payload, context) -> QuestClientState.acceptPersonal(payload));
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			QuestClientState.reset();
			InventedProfessionTextures.clear(client);
		});
		ClientTickEvents.END_CLIENT_TICK.register(ProgressionClient::tick);
	}

	private static void tick(Minecraft client) {
		while (QUEST_LOG.consumeClick()) {
			if (client.player != null && client.gui.screen() == null) client.gui.setScreen(new QuestLogScreen(""));
		}
	}
}
