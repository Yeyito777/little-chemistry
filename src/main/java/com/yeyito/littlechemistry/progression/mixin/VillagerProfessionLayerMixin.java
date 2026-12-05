package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.client.InventedProfessionRenderState;
import com.yeyito.littlechemistry.progression.InventedProfessions;
import com.yeyito.littlechemistry.progression.client.InventedProfessionTextures;
import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.VillagerDataHolderRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.VillagerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Invented professions wear their runtime robe instead of a (missing) profession texture file. */
@Mixin(VillagerProfessionLayer.class)
public abstract class VillagerProfessionLayerMixin {
	@ModifyVariable(method = "submit", at = @At("STORE"), ordinal = 1)
	private Identifier littlechemistry$robe(Identifier texture, com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, LivingEntityRenderState state, float yRot,
			float xRot) {
		VillagerData data = state instanceof VillagerDataHolderRenderState holder ? holder.getVillagerData() : null;
		if (data == null || !InventedProfessions.isInvented(data)) return texture;
		Identifier robe = state instanceof InventedProfessionRenderState invented ? invented.littlechemistry$robe() : null;
		return robe != null ? robe : InventedProfessionTextures.texture(null);
	}
}
