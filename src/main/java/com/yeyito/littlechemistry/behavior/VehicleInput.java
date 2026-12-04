package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.entity.player.Input;

/**
 * What the pilot is pressing: {@code forward} is W minus S and {@code strafe} is D minus A (each -1, 0, or 1),
 * {@code jump} is Jump, {@code down} is Sprint (Ctrl), and the two actions are the Vehicle Action keys (V and B by
 * default). Sneak always dismounts.
 */
public record VehicleInput(float forward, float strafe, boolean jump, boolean down, boolean action1,
		boolean action2) {
	public static final VehicleInput NONE = new VehicleInput(0.0F, 0.0F, false, false, false, false);

	public static VehicleInput of(Input keys, boolean action1, boolean action2) {
		return new VehicleInput(
				(keys.forward() ? 1.0F : 0.0F) - (keys.backward() ? 1.0F : 0.0F),
				(keys.right() ? 1.0F : 0.0F) - (keys.left() ? 1.0F : 0.0F),
				keys.jump(), keys.sprint(), action1, action2);
	}
}
