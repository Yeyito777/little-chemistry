package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * After an item's interactLivingEntity uses up the held stack, vanilla clears the hand. A generated behavior that
 * already put the result in the hand (milking with the last copper bucket: createFilledResult, then setItemInHand)
 * lost it; the hand is cleared only while it still holds the used-up stack.
 */
@Mixin(Player.class)
abstract class PlayerInteractOnMixin {
	@WrapWithCondition(method = "interactOn", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;setItemInHand(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;)V"))
	private boolean littleChemistry$keepReplacedHandItem(Player player, InteractionHand hand, ItemStack empty) {
		return player.getItemInHand(hand).isEmpty();
	}
}
