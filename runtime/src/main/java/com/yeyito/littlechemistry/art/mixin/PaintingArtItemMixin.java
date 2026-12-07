package com.yeyito.littlechemistry.art.mixin;

import com.yeyito.littlechemistry.art.DynamicArt;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A broken or picked invented painting gives back the invention's own item, not a plain painting. */
@Mixin(Painting.class)
public abstract class PaintingArtItemMixin {
	@ModifyArg(method = "dropItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/decoration/painting/Painting;spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/item/ItemEntity;"), index = 1)
	private ItemStack littleChemistry$inventedDrop(ItemStack plain) {
		ItemStack invented = DynamicArt.itemFor(((Painting) (Object) this).getVariant().value());
		if (invented == null) return plain;
		ItemStack name = plain;
		if (name.getCustomName() != null) invented.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, name.getCustomName());
		return invented;
	}

	@Inject(method = "getPickResult", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$inventedPick(CallbackInfoReturnable<ItemStack> result) {
		ItemStack invented = DynamicArt.itemFor(((Painting) (Object) this).getVariant().value());
		if (invented != null) result.setReturnValue(invented);
	}
}
