package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server whenever a placed generated block drops its loot (mined by hand or tool, blown up, broken by
 * water or a falling support), after the definition's own drops were rolled. Edit {@code drops.drops()} in place:
 * add, remove, resize, or change stacks to follow the block's state (a berry bush drops what is left on it).
 */
public interface BlockDropsBehavior extends DynamicBehavior {
	void blockDrops(DynamicBlockDrops drops);
}
