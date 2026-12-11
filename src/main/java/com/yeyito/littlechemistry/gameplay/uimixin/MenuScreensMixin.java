package com.yeyito.littlechemistry.gameplay.uimixin;

import com.yeyito.littlechemistry.client.ui.StationCraftingScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Crafting menus (tables, the portable table, crafting stations) open Little Chemistry's station screen, the same
 * way vanilla's constructor would. {@code -Dlittlechemistry.vanillaCraftingScreen=true} keeps vanilla's.
 */
@Mixin(MenuScreens.class)
public abstract class MenuScreensMixin {
	@Inject(method = "create", at = @At("HEAD"), cancellable = true)
	private static <T extends AbstractContainerMenu> void littleChemistry$stationScreen(MenuType<T> type,
			Minecraft minecraft, int containerId, Component title, CallbackInfo callback) {
		if (type != MenuType.CRAFTING || minecraft.player == null
				|| Boolean.getBoolean("littlechemistry.vanillaCraftingScreen")) return;
		CraftingMenu menu = MenuType.CRAFTING.create(containerId, minecraft.player.getInventory());
		StationCraftingScreen screen = new StationCraftingScreen(menu, minecraft.player.getInventory(), title);
		minecraft.player.containerMenu = menu;
		minecraft.gui.setScreen(screen);
		callback.cancel();
	}
}
