package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.crafting.SharedCraftingContainer;
import com.yeyito.littlechemistry.crafting.StationTableWork;
import com.yeyito.littlechemistry.ladder.mixin.TransientCraftingContainerAccessor;
import com.yeyito.littlechemistry.station.StationWork;
import com.yeyito.littlechemistry.station.StationWorkMenu;
import com.yeyito.littlechemistry.station.StationWorkStatus;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;

/**
 * Whether a crafting result may be taken: on the server from the table's work; on a client from the status its menu
 * received (so the client does not predict a take the server refuses).
 */
public final class StationGate {
	private StationGate() {
	}

	public static boolean mayTake(CraftingContainer grid) {
		if (grid instanceof SharedCraftingContainer table) return StationTableWork.mayTake(table);
		if (grid instanceof TransientCraftingContainer transientGrid
				&& ((TransientCraftingContainerAccessor) transientGrid).littleChemistry$menu() instanceof StationWorkMenu menu) {
			StationWorkStatus status = menu.littleChemistry$stationWork();
			if (status == null) return true;
			return status.state() == StationWork.State.DONE
					|| status.state() == StationWork.State.IDLE && status.total() == 0;
		}
		return true;
	}

	public static void taken(CraftingContainer grid) {
		if (grid instanceof SharedCraftingContainer table) StationTableWork.taken(table);
	}
}
