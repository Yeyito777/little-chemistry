package com.yeyito.littlechemistry.modifier.mixin;

import com.yeyito.littlechemistry.modifier.ModifierEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hosts roll modifiers when a player takes a crafted or smelted result. */
@Mixin(Item.class)
public abstract class ItemModifierCraftedMixin {
	@Inject(method = "onCraftedBy", at = @At("HEAD"))
	private void littleChemistry$modifierCrafted(ItemStack stack, Player player, CallbackInfo callback) {
		if (player instanceof ServerPlayer && !stack.isEmpty()) ModifierEvents.ITEM_CRAFTED.invoker().crafted(stack, player);
	}
}
