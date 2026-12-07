package com.yeyito.littlechemistry.player.mixin.client;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a transformed player's shape puppet walk in step with the player. */
@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
	@Accessor("speedOld")
	float littleChemistry$getSpeedOld();

	@Accessor("speedOld")
	void littleChemistry$setSpeedOld(float value);

	@Accessor("speed")
	float littleChemistry$getSpeed();

	@Accessor("speed")
	void littleChemistry$setSpeed(float value);

	@Accessor("position")
	float littleChemistry$getPosition();

	@Accessor("position")
	void littleChemistry$setPosition(float value);
}
