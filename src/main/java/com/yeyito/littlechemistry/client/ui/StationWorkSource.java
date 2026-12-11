package com.yeyito.littlechemistry.client.ui;

import com.yeyito.littlechemistry.station.StationProfile;
import com.yeyito.littlechemistry.station.StationWorkMenu;
import com.yeyito.littlechemistry.station.StationWorkStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** The station's work for the panel, from the runtime's synced {@link StationWorkStatus}; the crank is a menu button. */
final class StationWorkSource implements CraftPanel.Source {
	@Override
	public CraftPanel.Work work(AbstractContainerMenu menu) {
		if (!(menu instanceof StationWorkMenu stationMenu)) return null;
		StationWorkStatus status = stationMenu.littleChemistry$stationWork();
		if (status == null) return null;
		boolean hasCharge = status.chargeCapacity() > 0 && status.mode().drawsCharge(status.chargePerTick());
		double charge = status.chargeCapacity() <= 0 ? 0 : Math.min(1, status.charge() / (double) status.chargeCapacity());
		return new CraftPanel.Work(CraftPanel.WorkMode.valueOf(status.mode().name()), status.tier(),
				status.depthCap() == StationProfile.UNCAPPED ? -1 : status.depthCap(), status.outputDepth(),
				status.fraction(), CraftPanel.WorkState.valueOf(status.state().name()), status.requiredTier(), charge,
				hasCharge);
	}

	@Override
	public void crank(AbstractContainerMenu menu, boolean held) {
		if (!(menu instanceof StationWorkMenu)) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gameMode == null) return;
		minecraft.gameMode.handleInventoryButtonClick(menu.containerId,
				held ? StationWorkMenu.CRANK_START_BUTTON : StationWorkMenu.CRANK_STOP_BUTTON);
	}
}
