package com.yeyito.littlechemistry.progression.mixin;

import net.minecraft.advancements.AdvancementNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

/** A node's children, so a removed invented node can be unlinked from its surviving (vanilla) parent. */
@Mixin(AdvancementNode.class)
public interface AdvancementNodeAccessor {
	@Accessor("children")
	Set<AdvancementNode> littlechemistry$children();
}
