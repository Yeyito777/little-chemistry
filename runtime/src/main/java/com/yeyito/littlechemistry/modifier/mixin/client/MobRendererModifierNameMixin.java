package com.yeyito.littlechemistry.modifier.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.modifier.client.ModifierClient;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A modified mob shows its (prefixed) name tag under the crosshair, like a named mob. */
@Mixin(MobRenderer.class)
public abstract class MobRendererModifierNameMixin {
	@ModifyReturnValue(method = "shouldShowName(Lnet/minecraft/world/entity/Mob;D)Z", at = @At("RETURN"))
	private boolean littleChemistry$modifierName(boolean show, Mob mob, double distanceSq) {
		return show || ModifierClient.showName(mob, distanceSq);
	}
}
