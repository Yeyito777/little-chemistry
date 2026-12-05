package com.yeyito.littlechemistry.player.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.player.PlayerFormRuntime;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Forms with {@code glide} let a player glide like with an elytra but without one. Vanilla's glide wear then has no
 * glider to damage, so that step is skipped instead of picking from an empty list.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityGlideMixin {
	@Inject(method = "canGlide", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$formGlide(CallbackInfoReturnable<Boolean> info) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self instanceof Player player && PlayerFormRuntime.canGlide(player) && !self.onGround()
				&& !self.isPassenger() && !self.hasEffect(MobEffects.LEVITATION)) {
			info.setReturnValue(true);
		}
	}

	@WrapOperation(method = "updateFallFlying", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/util/Util;getRandom(Ljava/util/List;Lnet/minecraft/util/RandomSource;)Ljava/lang/Object;"))
	private Object littleChemistry$noGliderToWear(List<?> slots, RandomSource random, Operation<Object> original) {
		return slots.isEmpty() ? null : original.call(slots, random);
	}

	@WrapOperation(method = "updateFallFlying", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack littleChemistry$noGliderStack(LivingEntity self, EquipmentSlot slot, Operation<ItemStack> original) {
		return slot == null ? ItemStack.EMPTY : original.call(self, slot);
	}

	@WrapOperation(method = "updateFallFlying", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V"))
	private void littleChemistry$noGliderWear(ItemStack stack, int amount, LivingEntity owner, EquipmentSlot slot,
			Operation<Void> original) {
		if (slot != null) original.call(stack, amount, owner, slot);
	}
}
