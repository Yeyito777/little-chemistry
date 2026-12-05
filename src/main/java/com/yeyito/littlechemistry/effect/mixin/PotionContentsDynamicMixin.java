package com.yeyito.littlechemistry.effect.mixin;

import com.yeyito.littlechemistry.effect.DynamicEffects;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Invented potions read "Potion of X", "Splash Potion of X", "Arrow of X", and may override their colour. */
@Mixin(PotionContents.class)
public abstract class PotionContentsDynamicMixin {
	@Shadow public abstract Optional<Holder<Potion>> potion();
	@Shadow public abstract Optional<Integer> customColor();
	@Shadow public abstract Optional<String> customName();

	@Inject(method = "getName", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$inventedName(String prefix, CallbackInfoReturnable<Component> result) {
		if (customName().isPresent() || potion().isEmpty()) return;
		DynamicEffects.PotionBinding binding = DynamicEffects.potionBinding(potion().get());
		if (binding == null) return;
		String name = binding.spec().displayName();
		String text;
		if (prefix.contains(".splash_potion.")) text = "Splash Potion of " + name;
		else if (prefix.contains(".lingering_potion.")) text = "Lingering Potion of " + name;
		else if (prefix.contains(".tipped_arrow.")) text = "Arrow of " + name;
		else text = "Potion of " + name;
		result.setReturnValue(Component.literal(text));
	}

	@Inject(method = "getColorOr", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$inventedColor(int defaultColor, CallbackInfoReturnable<Integer> result) {
		if (customColor().isPresent() || potion().isEmpty()) return;
		DynamicEffects.PotionBinding binding = DynamicEffects.potionBinding(potion().get());
		if (binding != null && binding.spec().color() >= 0) result.setReturnValue(0xFF000000 | binding.spec().color());
	}
}
