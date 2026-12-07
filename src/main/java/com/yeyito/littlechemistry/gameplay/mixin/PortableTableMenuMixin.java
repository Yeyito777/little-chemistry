package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Crafting Table on a Stick moved by a click keeps its grid. */
@Mixin(AbstractContainerMenu.class)
public abstract class PortableTableMenuMixin {
	@Inject(method = "clicked", at = @At("TAIL"))
	private void littleChemistry$reattachMovedPortableTables(int slotIndex, int buttonNum, ContainerInput input,
			Player player, CallbackInfo callback) {
		if (!(player instanceof ServerPlayer serverPlayer)) return;
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null || !manager.belongsTo(serverPlayer.level())) return;
		AbstractContainerMenu menu = (AbstractContainerMenu)(Object)this;
		for (var slot : menu.slots) manager.reconcilePortableStack(slot.getItem(), serverPlayer.level());
		manager.reconcilePortableStack(menu.getCarried(), serverPlayer.level());
	}
}
