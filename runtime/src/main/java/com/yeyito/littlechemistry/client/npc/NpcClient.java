package com.yeyito.littlechemistry.client.npc;

import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.LcRuntime;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.network.NpcChatActionPayload;
import com.yeyito.littlechemistry.network.NpcChatPayload;
import com.yeyito.littlechemistry.npc.NpcDefinitions;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;

/** Client side of talking NPCs: the chat screen and the Talk key (N by default), when a host offers them. */
public final class NpcClient {
	private NpcClient() {
	}

	public static void register() {
		if (!LcRuntime.offers(Capability.NPC)) return;
		KeyMapping.Category category = KeyMapping.Category.register(Engine.id("npc"));
		KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.little_chemistry.npc_talk",
				com.yeyito.littlechemistry.client.LittleChemistryKeys.NPC_TALK, category));
		ClientPlayNetworking.registerGlobalReceiver(NpcChatPayload.TYPE, (payload, context) -> show(payload));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (key.consumeClick()) talk(client);
		});
	}

	private static void show(NpcChatPayload payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.gui.screen() instanceof NpcChatScreen screen && screen.entityId() == payload.entityId()) {
			screen.update(payload);
			return;
		}
		if (payload.closed()) return;
		if (client.gui.screen() == null || client.gui.screen() instanceof NpcChatScreen) client.gui.setScreen(new NpcChatScreen(payload));
	}

	/** The character under the crosshair, else the nearest one within reach. */
	private static void talk(Minecraft client) {
		if (client.player == null || client.level == null || client.gui.screen() != null) return;
		Entity target = client.crosshairPickEntity;
		if (!isNpc(target)) {
			target = client.level.getEntities(client.player, new AABB(client.player.blockPosition()).inflate(6),
					NpcClient::isNpc).stream().min(Comparator.comparingDouble(client.player::distanceToSqr)).orElse(null);
		}
		if (target != null) {
			ClientPlayNetworking.send(new NpcChatActionPayload(NpcChatActionPayload.OPEN, target.getId(), ""));
		}
	}

	/** Entities a host makes talk besides generated NPCs (a host's own talking mobs). */
	private static final java.util.List<java.util.function.Predicate<Entity>> TALKERS =
			new java.util.concurrent.CopyOnWriteArrayList<>();

	/** Lets the talk key open a chat with entities this predicate accepts (their server side answers it). */
	public static void addTalker(java.util.function.Predicate<Entity> talks) {
		TALKERS.add(talks);
	}

	private static boolean isNpc(Entity entity) {
		for (java.util.function.Predicate<Entity> talker : TALKERS) {
			if (talker.test(entity)) return true;
		}
		if (!(entity instanceof DynamicCarrierEntity carrier)) return false;
		DynamicContentDefinition definition = carrier.definition();
		return definition != null && NpcDefinitions.npc(definition) != null;
	}
}
