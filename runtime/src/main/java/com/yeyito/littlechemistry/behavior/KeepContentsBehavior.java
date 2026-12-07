package com.yeyito.littlechemistry.behavior;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/**
 * Shulker-box style blocks: when this placed block is removed and returns true, its stored items (storage or
 * workstation slots), block state ({@code DynamicBlockState}) and workstation state are not spilled; they travel in
 * the block's own dropped item (shown in its tooltip) and come back when that item is placed again. If the removal
 * drops no item of this block (creative mode, wrong tool, /setblock), the items spill as usual instead.
 */
public interface KeepContentsBehavior extends DynamicBehavior {
	/** Decides per removal, e.g. only when sealed; {@code state} is the block's state at that moment (read-only). */
	boolean keepContentsWhenMined(ServerLevel level, BlockPos position, Map<String, String> state);
}
