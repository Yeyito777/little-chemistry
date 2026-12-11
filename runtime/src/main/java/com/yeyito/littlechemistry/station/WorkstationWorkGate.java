package com.yeyito.littlechemistry.station;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import org.jspecify.annotations.Nullable;

/**
 * The station ladder applied to AI workstations. Every workstation gets its profile (declared tier and mode, or the
 * host's defaults), so its cap holds: a cached recipe whose result is deeper than the cap never completes. A
 * workstation that declares its work ({@code DynamicWorkstationSpec.work}) also has the engine time each craft: its
 * generated {@code tryCompleteRecipe} succeeds only once the work is done (cranked, powered from the block's own
 * energy buffer, or automatic), and the first craft of a freshly invented recipe is free.
 */
public final class WorkstationWorkGate {
	private WorkstationWorkGate() {
	}

	/** Server tick of a workstation, after its recipe was refreshed. */
	public static void tick(DynamicBlockEntity entity, DynamicContentDefinition definition) {
		StationWork work = work(entity, definition);
		work.target(entity.currentRecipeKey(), entity.currentRecipeKey() == 0 ? 0
				: CraftingDepth.of(entity.recipeOutput()));
		if (!timed(definition)) return;
		if (work.active() || work.isCranked()) work.tick(amount -> {
			if (entity.transport().charge() < amount) return false;
			entity.transport().takeCharge(amount);
			return true;
		});
	}

	/** Whether the current recipe may complete now. */
	public static boolean mayComplete(DynamicBlockEntity entity, DynamicContentDefinition definition) {
		StationWork work = work(entity, definition);
		work.target(entity.currentRecipeKey(), CraftingDepth.of(entity.recipeOutput()));
		if (work.isOverCap()) return false;
		return !timed(definition) || work.mayTake();
	}

	public static void completed(DynamicBlockEntity entity, DynamicContentDefinition definition) {
		if (timed(definition)) work(entity, definition).consume();
	}

	/** A recipe was just invented here: its first craft needs no work. */
	public static void invented(DynamicBlockEntity entity, DynamicContentDefinition definition) {
		StationWork work = work(entity, definition);
		long key = entity.currentRecipeKey();
		if (key == 0) return;
		work.target(key, CraftingDepth.of(entity.recipeOutput()));
		work.prepay(key);
	}

	public static @Nullable StationWorkStatus status(DynamicBlockEntity entity, @Nullable DynamicContentDefinition definition) {
		if (definition == null || !(definition.workstation() != null)) return null;
		StationWork work = work(entity, definition);
		return work.status(entity.transport().charge(), entity.transport().chargeCapacity());
	}

	private static boolean timed(DynamicContentDefinition definition) {
		return definition.workstation() != null && definition.workstation().work() != null;
	}

	private static StationWork work(DynamicBlockEntity entity, DynamicContentDefinition definition) {
		StationProfile profile = StationLadder.workstationProfile(definition);
		StationWork work = entity.stationWork();
		if (work == null) {
			work = new StationWork(profile);
			entity.setStationWork(work);
		} else {
			work.setProfile(profile);
		}
		return work;
	}
}
