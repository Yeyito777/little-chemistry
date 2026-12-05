package com.yeyito.littlechemistry.effect.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.effect.DynamicEffects;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/**
 * {@code little_chemistry:<id>} of an invented effect or potion resolves to its bound carrier in the mob-effect and
 * potion registries, so commands ({@code /effect give @s little_chemistry:quicksilver_poisoning}), food effects, potion
 * components, and generated code can name it. Only misses in those two registries are looked at.
 */
@Mixin(MappedRegistry.class)
public abstract class MappedRegistryAliasMixin {
	@ModifyReturnValue(method = "get(Lnet/minecraft/resources/Identifier;)Ljava/util/Optional;", at = @At("RETURN"))
	private Optional<?> littleChemistry$aliasById(Optional<?> original, @Local(argsOnly = true) Identifier id) {
		if (original.isPresent() || id == null || !LittleChemistry.MOD_ID.equals(id.getNamespace())) return original;
		Holder.Reference<?> alias = alias(id);
		return alias == null ? original : Optional.of(alias);
	}

	@ModifyReturnValue(method = "get(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;", at = @At("RETURN"))
	private Optional<?> littleChemistry$aliasByKey(Optional<?> original, @Local(argsOnly = true) ResourceKey<?> key) {
		if (original.isPresent() || key == null || !LittleChemistry.MOD_ID.equals(key.identifier().getNamespace())) {
			return original;
		}
		Holder.Reference<?> alias = alias(key.identifier());
		return alias == null ? original : Optional.of(alias);
	}

	@ModifyReturnValue(method = "getValue(Lnet/minecraft/resources/Identifier;)Ljava/lang/Object;", at = @At("RETURN"))
	private Object littleChemistry$aliasValueById(Object original, @Local(argsOnly = true) Identifier id) {
		if (original != null || id == null || !LittleChemistry.MOD_ID.equals(id.getNamespace())) return original;
		Holder.Reference<?> alias = alias(id);
		return alias == null ? null : alias.value();
	}

	@ModifyReturnValue(method = "getValue(Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;", at = @At("RETURN"))
	private Object littleChemistry$aliasValueByKey(Object original, @Local(argsOnly = true) ResourceKey<?> key) {
		if (original != null || key == null || !LittleChemistry.MOD_ID.equals(key.identifier().getNamespace())) {
			return original;
		}
		Holder.Reference<?> alias = alias(key.identifier());
		return alias == null ? null : alias.value();
	}

	private Holder.Reference<?> alias(Identifier id) {
		Object self = this;
		if (self == BuiltInRegistries.MOB_EFFECT) return DynamicEffects.aliasEffect(id.getPath());
		if (self == BuiltInRegistries.POTION) return DynamicEffects.aliasPotion(id.getPath());
		return null;
	}
}
