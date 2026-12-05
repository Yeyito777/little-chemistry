package com.yeyito.littlechemistry.art.mixin;

import com.yeyito.littlechemistry.art.DynamicArt;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPattern;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** An invented pattern's item is the loom's pattern item for it (vanilla reads a static PROVIDES_BANNER_PATTERNS). */
@Mixin(LoomMenu.class)
public abstract class LoomArtPatternMixin {
	@Shadow @Final private HolderGetter<BannerPattern> patternGetter;

	@Inject(method = "isPatternItem", at = @At("HEAD"), cancellable = true)
	private static void littleChemistry$inventedPatternItem(ItemStack stack, CallbackInfoReturnable<Boolean> result) {
		if (DynamicArt.isPatternItem(stack)) result.setReturnValue(true);
	}

	@Inject(method = "getSelectablePatterns", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$inventedPatterns(ItemStack stack, CallbackInfoReturnable<List<Holder<BannerPattern>>> result) {
		List<Holder<BannerPattern>> patterns = DynamicArt.patternsOf(stack, patternGetter);
		if (patterns != null) result.setReturnValue(List.copyOf(patterns));
	}
}
