package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.client.InventedProfessionRenderState;
import com.yeyito.littlechemistry.progression.InventedProfessions;
import com.yeyito.littlechemistry.progression.client.InventedProfessionTextures;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carries an invented villager's robe into its render state. */
@Mixin(VillagerRenderer.class)
public abstract class VillagerRendererProgressionMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/npc/villager/Villager;Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;F)V",
			at = @At("TAIL"))
	private void littlechemistry$robe(Villager villager, VillagerRenderState state, float partialTicks, CallbackInfo ci) {
		((InventedProfessionRenderState) state).littlechemistry$setRobe(InventedProfessions.isInvented(villager.getVillagerData())
				? InventedProfessionTextures.texture(InventedProfessions.owner(villager)) : null);
	}
}
