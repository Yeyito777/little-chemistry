package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.ProgressionPlayers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Crafted results (crafting grids, furnaces, stations) count toward craft objectives. */
@Mixin(ItemStack.class)
public abstract class ItemStackCraftedMixin {
	@Inject(method = "onCraftedBy", at = @At("HEAD"))
	private void littlechemistry$crafted(Player player, int craftCount, CallbackInfo ci) {
		if (player instanceof ServerPlayer serverPlayer) {
			ItemStack self = (ItemStack) (Object) this;
			ProgressionPlayers.crafted(serverPlayer, self, craftCount > 0 ? craftCount : self.getCount());
		}
	}
}
