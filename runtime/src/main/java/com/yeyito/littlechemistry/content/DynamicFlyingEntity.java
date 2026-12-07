package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import com.yeyito.littlechemistry.creature.FlutterGoal;
import com.yeyito.littlechemistry.creature.GlideMoveControl;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;

/** Flying carrier family with native aerial navigation; its style picks hovering, bird, bat, or gliding flight. */
public class DynamicFlyingEntity extends DynamicCarrierEntity {
	public DynamicFlyingEntity(EntityType<? extends DynamicFlyingEntity> type, Level level) {
		super(type, level);
		this.moveControl = new FlyingMoveControl<>(this, 20, true);
		setNoGravity(true);
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
		navigation.setCanOpenDoors(false);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected DynamicMovementStyle defaultStyle() {
		return DynamicMovementStyle.HOVER;
	}

	@Override
	protected void applyMovementStyle(DynamicMovementStyle style) {
		switch (style) {
			case BIRD -> installMovement(new FlyingMoveControl<>(this, 10, false), createNavigation(level()));
			case GLIDE -> installMovement(new GlideMoveControl(this), createNavigation(level()));
			default -> installMovement(new FlyingMoveControl<>(this, 20, true), createNavigation(level()));
		}
		setNoGravity(style != DynamicMovementStyle.BIRD);
	}

	@Override
	protected Goal createWanderGoal() {
		return switch (movementStyle()) {
			case BAT -> new FlutterGoal(this);
			case GLIDE -> new GlideMoveControl.CruiseGoal(this);
			default -> new WaterAvoidingRandomFlyingGoal(this, 1.0);
		};
	}
}
