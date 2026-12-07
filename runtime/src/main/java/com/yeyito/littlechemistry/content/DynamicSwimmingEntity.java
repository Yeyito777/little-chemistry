package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import com.yeyito.littlechemistry.creature.SwimControls;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/**
 * Swimming carrier family: water navigation and swim movement like vanilla fish, dolphins, and axolotls. Fish and
 * swimmers stay in water and dry out on land (fish flop); amphibious ones walk ashore and never drown.
 */
public class DynamicSwimmingEntity extends DynamicCarrierEntity {
	private static final int DRY_OUT_TICKS = 300;

	public DynamicSwimmingEntity(EntityType<? extends DynamicSwimmingEntity> type, Level level) {
		super(type, level);
		this.moveControl = SwimControls.moveControl(this, DynamicMovementStyle.SWIMMER);
		this.lookControl = new SmoothSwimmingLookControl(this, 10);
		setPathfindingMalus(PathType.WATER, 0.0F);
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		return new WaterBoundPathNavigation(this, level);
	}

	@Override
	protected DynamicMovementStyle defaultStyle() {
		return DynamicMovementStyle.SWIMMER;
	}

	@Override
	protected void applyMovementStyle(DynamicMovementStyle style) {
		installMovement(SwimControls.moveControl(this, style), style == DynamicMovementStyle.AMPHIBIOUS
				? new AmphibiousPathNavigation(this, level()) : new WaterBoundPathNavigation(this, level()));
	}

	@Override
	protected Goal createWanderGoal() {
		return switch (movementStyle()) {
			case FISH -> new RandomSwimmingGoal(this, 1.0, 40);
			case AMPHIBIOUS -> new RandomStrollGoal(this, 1.0);
			default -> new RandomSwimmingGoal(this, 1.0, 10);
		};
	}

	@Override
	protected void travelInWater(Vec3 input, double baseGravity, boolean isFalling, double oldY) {
		if (getControllingPassenger() != null) {
			super.travelInWater(input, baseGravity, isFalling, oldY);
			return;
		}
		DynamicMovementStyle style = movementStyle();
		moveRelative(style == DynamicMovementStyle.FISH ? 0.01F : getSpeed(), input);
		move(MoverType.SELF, getDeltaMovement());
		setDeltaMovement(getDeltaMovement().scale(0.9));
		if (style != DynamicMovementStyle.AMPHIBIOUS && getTarget() == null) {
			setDeltaMovement(getDeltaMovement().add(0.0, -0.005, 0.0));
		}
	}

	@Override
	public void aiStep() {
		if (movementStyle() == DynamicMovementStyle.FISH && !isInWater() && onGround() && verticalCollision) {
			setDeltaMovement(getDeltaMovement().add((random.nextFloat() * 2.0F - 1.0F) * 0.05F, 0.4F,
					(random.nextFloat() * 2.0F - 1.0F) * 0.05F));
			setOnGround(false);
			needsSync = true;
		}
		super.aiStep();
	}

	@Override
	public void baseTick() {
		int air = getAirSupply();
		super.baseTick();
		if (!(level() instanceof ServerLevel level) || !isAlive()) return;
		if (!movementStyle().driesOut() || isInWaterOrRain() || getVehicle() != null) {
			setAirSupply(getMaxAirSupply());
			return;
		}
		setAirSupply(air - 1);
		if (getAirSupply() <= -20) {
			setAirSupply(0);
			hurtServer(level, damageSources().dryOut(), 2.0F);
		}
	}

	@Override
	public int getMaxAirSupply() {
		return DRY_OUT_TICKS;
	}

	@Override
	public boolean checkSpawnObstruction(net.minecraft.world.level.LevelReader level) {
		return level.isUnobstructed(this);
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}
}
