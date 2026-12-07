package com.yeyito.littlechemistry.behavior;

/**
 * Shapes a generated mob's AI with Minecraft goals. Runs on the server whenever a carrier takes up this behavior: when
 * it spawns, every time it loads, and after the behavior is replaced, always starting from the default goals.
 */
public interface EntityGoalsBehavior extends DynamicBehavior {
	void entityGoals(DynamicEntityGoals goals);
}
