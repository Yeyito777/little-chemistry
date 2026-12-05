package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Right-click on a generated entity: talking NPCs open their chat (sneak-right-click keeps the normal interaction). */
public final class NpcInteraction {
	private NpcInteraction() {
	}

	/** Whether the click opened (server) or will open (client) a conversation, after the entity's own behavior passed. */
	public static boolean talk(Player player, InteractionHand hand, Entity entity, DynamicContentDefinition definition) {
		if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive()) return false;
		if (NpcDefinitions.npc(definition) == null) return false;
		if (!(player instanceof ServerPlayer serverPlayer)) return true;
		NpcConversations conversations = NpcServer.active();
		return conversations != null && conversations.open(serverPlayer, entity);
	}
}
