package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.LcRuntime;

/**
 * The talking-NPC persona of a definition, if it has one and its host offers {@link Capability#NPC}: otherwise the
 * entity is a silent creature (no chat, no Talk key target, no NPC trades or gifts).
 */
public final class NpcDefinitions {
	private NpcDefinitions() {
	}

	public static DynamicNpcSpec npc(DynamicContentDefinition definition) {
		if (definition == null || definition.type() != DynamicContentType.ENTITY) return null;
		if (definition.npc() == null || !LcRuntime.offers(Capability.NPC, definition.host())) return null;
		return definition.npc();
	}
}
