package com.yeyito.littlechemistry.gameplay.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.space.SpaceMovement;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets invented rockets and jetpacks reach space. Vanilla rubber-bands a player moving more than about 10 blocks per
 * tick and kicks anyone "floating" for 4 seconds without flight allowed; a climb to y = 1,000,000 needs hundreds of
 * blocks per tick for minutes. Vertical speed is never limited; horizontal speed keeps the vanilla limit below the build
 * top; nothing is limited above it, where there is nothing to cheat past.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class SpaceMovementCheckMixin {
	@Shadow public ServerPlayer player;
	@Shadow private double firstGoodX;
	@Shadow private double firstGoodY;
	@Shadow private double firstGoodZ;
	@Shadow private double vehicleFirstGoodX;
	@Shadow private double vehicleFirstGoodY;
	@Shadow private double vehicleFirstGoodZ;
	@Shadow private boolean clientIsFloating;
	@Shadow private boolean clientVehicleIsFloating;
	@Shadow private Entity lastVehicle;
	@Unique private double littleChemistry$targetX;
	@Unique private double littleChemistry$targetY;
	@Unique private double littleChemistry$targetZ;

	@Inject(method = "handlePlayerPositionChange", at = @At("HEAD"))
	private void littleChemistry$rememberTarget(double x, double y, double z, float yRot, float xRot,
			boolean onGround, boolean horizontalCollision, CallbackInfo callback) {
		littleChemistry$targetX = x;
		littleChemistry$targetY = y;
		littleChemistry$targetZ = z;
	}

	@WrapOperation(method = "handlePlayerPositionChange", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;shouldCheckPlayerMovement(Z)Z"))
	private boolean littleChemistry$allowRockets(ServerGamePacketListenerImpl self, boolean fallFlying,
			Operation<Boolean> original) {
		if (SpaceMovement.exempt(firstGoodX, firstGoodY, firstGoodZ,
				littleChemistry$targetX, littleChemistry$targetY, littleChemistry$targetZ)) {
			return false;
		}
		return original.call(self, fallFlying);
	}

	@ModifyExpressionValue(method = "handleMoveVehicle", at = @At(value = "CONSTANT", args = "doubleValue=100.0"))
	private double littleChemistry$allowRocketVehicles(double limit,
			@Local(argsOnly = true) ServerboundMoveVehiclePacket packet) {
		var target = packet.movingTo().position();
		return SpaceMovement.exempt(vehicleFirstGoodX, vehicleFirstGoodY, vehicleFirstGoodZ,
				target.x(), target.y(), target.z()) ? Double.MAX_VALUE : limit;
	}

	/** Climbing fast or being above the build top is not hovering. */
	@Inject(method = "tickPlayer", at = @At("HEAD"))
	private void littleChemistry$notFloatingWhileClimbing(CallbackInfoReturnable<Boolean> callback) {
		if (clientIsFloating && SpaceMovement.notHovering(player.yo, player.getY())) clientIsFloating = false;
		if (clientVehicleIsFloating && lastVehicle != null
				&& SpaceMovement.notHovering(vehicleFirstGoodY, lastVehicle.getY())) {
			clientVehicleIsFloating = false;
		}
	}
}
