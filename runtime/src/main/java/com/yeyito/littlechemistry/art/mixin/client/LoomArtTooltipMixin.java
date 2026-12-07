package com.yeyito.littlechemistry.art.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.art.DynamicArt;
import net.minecraft.client.gui.screens.inventory.LoomScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The loom's pattern-button tooltip names an invented pattern by the invention. */
@Mixin(LoomScreen.class)
public abstract class LoomArtTooltipMixin {
	@WrapOperation(method = "extractBackground", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/chat/Component;translatable(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;"))
	private MutableComponent littleChemistry$inventedPatternName(String key, Operation<MutableComponent> original) {
		MutableComponent name = DynamicArt.layerNameFromKey(key);
		return name != null ? name : original.call(key);
	}
}
