package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.enchantment.DynamicEnchantmentHooks;
import com.yeyito.littlechemistry.enchantment.DynamicEnchantments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentTarget;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Generated enchantments: item applicability that also names generated items (which share carrier items), and the
 * behavior hooks. Vanilla enchantments are untouched: every injection returns at once when this value is not bound.
 */
@Mixin(Enchantment.class)
public abstract class GeneratedEnchantmentMixin {
	@Inject(method = "isSupportedItem", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$supported(ItemStack item, CallbackInfoReturnable<Boolean> result) {
		var binding = DynamicEnchantments.binding((Enchantment) (Object) this);
		if (binding != null) result.setReturnValue(binding.supported().matches(item));
	}

	@Inject(method = "canEnchant", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$canEnchant(ItemStack item, CallbackInfoReturnable<Boolean> result) {
		var binding = DynamicEnchantments.binding((Enchantment) (Object) this);
		if (binding != null) result.setReturnValue(binding.supported().matches(item));
	}

	@Inject(method = "isPrimaryItem", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$primary(ItemStack item, CallbackInfoReturnable<Boolean> result) {
		var binding = DynamicEnchantments.binding((Enchantment) (Object) this);
		if (binding != null) result.setReturnValue(binding.supported().matches(item) && binding.primary().matches(item));
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void littleChemistry$tick(ServerLevel level, int enchantmentLevel, EnchantedItemInUse item, Entity entity,
			CallbackInfo callback) {
		var binding = DynamicEnchantments.binding((Enchantment) (Object) this);
		if (binding != null) DynamicEnchantmentHooks.tick(binding, level, enchantmentLevel, item, entity);
	}

	@Inject(method = "doPostAttack(Lnet/minecraft/server/level/ServerLevel;ILnet/minecraft/world/item/enchantment/EnchantedItemInUse;Lnet/minecraft/world/item/enchantment/EnchantmentTarget;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;)V",
			at = @At("TAIL"))
	private void littleChemistry$postAttack(ServerLevel level, int enchantmentLevel, EnchantedItemInUse item,
			EnchantmentTarget forTarget, Entity victim, DamageSource source, CallbackInfo callback) {
		if (forTarget != EnchantmentTarget.ATTACKER) return;
		var binding = DynamicEnchantments.binding((Enchantment) (Object) this);
		if (binding != null) DynamicEnchantmentHooks.postAttack(binding, level, enchantmentLevel, item, victim, source);
	}

	@Inject(method = "onHitBlock", at = @At("TAIL"))
	private void littleChemistry$hitBlock(ServerLevel level, int enchantmentLevel, EnchantedItemInUse weapon,
			Entity projectile, Vec3 position, BlockState hitBlock, CallbackInfo callback) {
		var binding = DynamicEnchantments.binding((Enchantment) (Object) this);
		if (binding != null) DynamicEnchantmentHooks.hitBlock(binding, level, enchantmentLevel, weapon, projectile, position);
	}
}
