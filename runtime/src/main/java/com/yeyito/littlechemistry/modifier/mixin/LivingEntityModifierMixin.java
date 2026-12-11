package com.yeyito.littlechemistry.modifier.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.modifier.ModifierEngine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Modifier shields, damage multipliers, hit/hurt triggers, and experience multipliers. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityModifierMixin {
	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$modifierShield(ServerLevel level, DamageSource source, float damage,
			CallbackInfoReturnable<Boolean> callback) {
		if (ModifierEngine.shielded((LivingEntity) (Object) this, source)) callback.setReturnValue(false);
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float littleChemistry$modifierDamage(float damage, @Local(argsOnly = true) ServerLevel level,
			@Local(argsOnly = true) DamageSource source) {
		return ModifierEngine.modifyDamage((LivingEntity) (Object) this, level, source, damage);
	}

	@Inject(method = "hurtServer", at = @At("RETURN"))
	private void littleChemistry$modifierHurt(ServerLevel level, DamageSource source, float damage,
			CallbackInfoReturnable<Boolean> callback) {
		if (callback.getReturnValueZ()) ModifierEngine.hurt((LivingEntity) (Object) this, level, source, damage);
	}

	@ModifyReturnValue(method = "getExperienceReward", at = @At("RETURN"))
	private int littleChemistry$modifierExperience(int experience, ServerLevel level, Entity killer) {
		return ModifierEngine.experience((LivingEntity) (Object) this, experience);
	}
}
