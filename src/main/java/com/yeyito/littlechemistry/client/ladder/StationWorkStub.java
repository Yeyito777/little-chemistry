package com.yeyito.littlechemistry.client.ladder;

import com.yeyito.littlechemistry.client.StationWorkPanel;
import com.yeyito.littlechemistry.gameplay.mixin.AbstractContainerScreenAccessor;
import com.yeyito.littlechemistry.station.StationWorkMenu;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;

/**
 * Placeholder work strip for crafting grids (the crafting table's crank, the benches' progress), drawn under the
 * Make Recipe button until the station screens get their own art.
 */
public final class StationWorkStub {
	private StationWorkStub() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (!(screen instanceof CraftingScreen crafting) || !(crafting.getMenu() instanceof StationWorkMenu menu)) return;
			StationWorkPanel panel = new StationWorkPanel(crafting.getMenu().containerId);
			AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor) crafting;
			ScreenEvents.afterExtract(screen).register((current, graphics, mouseX, mouseY, delta) ->
					panel.render(graphics, minecraft.font, menu.littleChemistry$stationWork(),
							bounds.littleChemistry$leftPos() + bounds.littleChemistry$imageWidth() + 4,
							bounds.littleChemistry$topPos() + 58, mouseX, mouseY));
			ScreenMouseEvents.allowMouseClick(screen).register((current, event) ->
					!panel.mouseClicked(event.x(), event.y(), menu.littleChemistry$stationWork()));
			ScreenMouseEvents.allowMouseRelease(screen).register((current, event) -> !panel.mouseReleased());
			ScreenEvents.remove(screen).register(current -> panel.releaseCrank());
		});
	}
}
