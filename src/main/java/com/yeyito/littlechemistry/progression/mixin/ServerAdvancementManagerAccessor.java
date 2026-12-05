package com.yeyito.littlechemistry.progression.mixin;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Lets invented advancements be swapped into the live advancement map. */
@Mixin(ServerAdvancementManager.class)
public interface ServerAdvancementManagerAccessor {
	@Mutable
	@Accessor("advancements")
	void littlechemistry$setAdvancements(Map<Identifier, AdvancementHolder> advancements);
}
