package com.yeyito.littlechemistry.player.mixin;

import com.yeyito.littlechemistry.player.PlayerFormRuntime;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A transformed player takes its shape's hitbox and eye height (before scale, which vanilla applies after). */
@Mixin(Avatar.class)
abstract class AvatarDimensionsMixin {
	@Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$shapeDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> info) {
		if (!((Object) this instanceof Player player)) return;
		EntityDimensions shaped = PlayerFormRuntime.dimensions(player, pose);
		if (shaped != null) info.setReturnValue(shaped);
	}
}
