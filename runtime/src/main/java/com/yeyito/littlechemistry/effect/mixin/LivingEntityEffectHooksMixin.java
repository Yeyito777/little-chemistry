package com.yeyito.littlechemistry.effect.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.effect.DynamicEffectEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;

/** Invented effects' hurt/attack callbacks (which may change the damage) and their end callback on removal. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityEffectHooksMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float littleChemistry$effectDamage(float damage, @Local(argsOnly = true) ServerLevel level,
			@Local(argsOnly = true) DamageSource source) {
		return DynamicEffectEvents.modifyDamage((LivingEntity) (Object) this, level, source, damage);
	}

	@Inject(method = "onEffectsRemoved", at = @At("HEAD"))
	private void littleChemistry$effectsEnded(Collection<MobEffectInstance> effects, CallbackInfo callback) {
		DynamicEffectEvents.removed((LivingEntity) (Object) this, effects);
	}
}
