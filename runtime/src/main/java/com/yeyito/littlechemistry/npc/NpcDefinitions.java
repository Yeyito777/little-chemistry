package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;

/** The talking-NPC persona of a definition, if it has one. */
public final class NpcDefinitions {
	private NpcDefinitions() {
	}

	public static DynamicNpcSpec npc(DynamicContentDefinition definition) {
		if (definition == null || definition.type() != DynamicContentType.ENTITY) return null;
		return definition.npc();
	}
}
