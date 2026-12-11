package com.yeyito.littlechemistry.modifier.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** "Vampiric Zombie": modifier names before a modified mob's name (name tags, death messages, chat). */
@Mixin(Entity.class)
public abstract class EntityModifierNameMixin {
	@ModifyReturnValue(method = "getDisplayName", at = @At("RETURN"))
	private Component littleChemistry$modifierPrefix(Component name) {
		if (!((Object) this instanceof LivingEntity living) || Modifiers.ENTITY == null || !Modifiers.display().namePrefix()) {
			return name;
		}
		return Modifiers.prefixed(Modifiers.data(living), name);
	}
}
