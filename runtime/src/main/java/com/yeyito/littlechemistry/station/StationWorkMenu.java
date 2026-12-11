package com.yeyito.littlechemistry.station;

import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * A menu that shows a station's work. Screens read {@link #littleChemistry$stationWork()} (synced through the menu's
 * data slots; null when the menu has no station) and send {@link #CRANK_START_BUTTON} on mouse down over their crank
 * and {@link #CRANK_STOP_BUTTON} on release or close, through the vanilla menu-button packet.
 */
public interface StationWorkMenu {
	int CRANK_START_BUTTON = 0x4C50;
	int CRANK_STOP_BUTTON = 0x4C51;

	@Nullable StationWorkStatus littleChemistry$stationWork();

	/** Server side: a player starts or stops cranking. Returns whether the menu handled it. */
	boolean littleChemistry$crank(ServerPlayer player, boolean held);
}
