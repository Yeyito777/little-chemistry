package com.yeyito.littlechemistry.art.mixin;

import com.yeyito.littlechemistry.art.DynamicArt;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Banner and shield tooltips name an invented pattern's layers by the invention ("Red Coiled Dragon"). */
@Mixin(BannerPatternLayers.Layer.class)
public abstract class BannerLayerNameMixin {
	@Shadow @Final private Holder<BannerPattern> pattern;
	@Shadow @Final private DyeColor color;

	@Inject(method = "description", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$inventedName(CallbackInfoReturnable<MutableComponent> result) {
		MutableComponent name = DynamicArt.layerName(pattern, color);
		if (name != null) result.setReturnValue(name);
	}
}
