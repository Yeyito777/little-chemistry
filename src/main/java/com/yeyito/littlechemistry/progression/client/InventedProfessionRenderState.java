package com.yeyito.littlechemistry.progression.client;

import net.minecraft.resources.Identifier;

/** A villager render state's invented-profession robe texture (null for vanilla jobs). */
public interface InventedProfessionRenderState {
	Identifier littlechemistry$robe();

	void littlechemistry$setRobe(Identifier robe);
}
