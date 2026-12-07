package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.behavior.DynamicEntityGoals.Default;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEntityDisposition;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/** The default goals creature mechanics add; each is a {@link Default} an {@code EntityGoalsBehavior} may remove. */
public final class CreatureGoals {
	public interface Adder {
		void add(Default key, GoalSelector selector, int priority, Goal goal);
	}

	private CreatureGoals() {
	}

	public static void addDefaults(DynamicCarrierEntity entity, DynamicCreatureSpec spec, Adder adder,
			GoalSelector goals, GoalSelector targets) {
		DynamicContentDefinition definition = entity.definition();
		DynamicEntityDisposition disposition = definition == null ? DynamicEntityDisposition.PASSIVE
				: definition.entity().disposition();
		boolean fights = disposition != DynamicEntityDisposition.PASSIVE;
		DynamicTamingSpec taming = spec.taming();
		DynamicBreedingSpec breeding = spec.breeding();
		if (!fights && (taming != null || breeding != null)) adder.add(Default.PANIC, goals, 1, new PanicGoal(entity, 1.25));
		if (taming != null) {
			if (taming.sits()) adder.add(Default.SIT, goals, 1, new SitWhenOrderedToGoal(entity));
			adder.add(Default.FOLLOW_OWNER, goals, 5, new FollowOwner(entity, 1.2, 8.0F, 2.5F));
			if (fights) {
				adder.add(Default.DEFEND_OWNER, targets, 1, new OwnerHurtByTargetGoal(entity));
				adder.add(Default.ASSIST_OWNER, targets, 2, new OwnerHurtTargetGoal(entity));
			}
			if (taming.guards() && fights) {
				adder.add(Default.GUARD, targets, 3, new NearestAttackableTargetGoal<>(entity, Mob.class, 10, true, false,
						(target, level) -> guarding(entity, target)));
			}
		}
		if (taming != null || breeding != null) {
			adder.add(Default.TEMPT, goals, 4, new TemptGoal(entity, 1.1, stack -> !entity.isTame() && taming != null
					&& DynamicItemMatcher.any(taming.items(), stack)
					|| breeding != null && DynamicItemMatcher.any(breeding.items(), stack), false));
		}
		if (breeding != null) {
			adder.add(Default.BREED, goals, 3, new BreedGoal(entity, 1.0, DynamicCarrierEntity.class));
			adder.add(Default.FOLLOW_PARENT, goals, 5, new FollowParent(entity, 1.1));
		}
		if (spec.boss() != null && spec.boss().arenaRadius() > 0.0) {
			adder.add(Default.RETURN_TO_ARENA, goals, 3, new ReturnToArena(entity));
		}
	}

	private static boolean guarding(DynamicCarrierEntity entity, LivingEntity target) {
		if (!entity.isTame() || entity.creature().petMode() != CreatureRuntime.PetMode.GUARD) return false;
		if (!(target instanceof Enemy) || target instanceof net.minecraft.world.entity.monster.Creeper) return false;
		var post = entity.creature().guardPost();
		return post == null || target.distanceToSqr(Vec3.atBottomCenterOf(post)) < 16.0 * 16.0;
	}

	/** Vanilla's follow-owner for any navigation (it refuses swimmers): walk, swim, or fly after the owner. */
	static final class FollowOwner extends Goal {
		private final DynamicCarrierEntity pet;
		private final double speed;
		private final float start;
		private final float stop;
		private LivingEntity owner;
		private int recalc;

		FollowOwner(DynamicCarrierEntity pet, double speed, float start, float stop) {
			this.pet = pet;
			this.speed = speed;
			this.start = start;
			this.stop = stop;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		private boolean following() {
			return pet.creature().petMode() == CreatureRuntime.PetMode.FOLLOW && !pet.unableToMoveToOwner();
		}

		@Override
		public boolean canUse() {
			LivingEntity candidate = pet.getOwner();
			if (candidate == null || !following() || pet.distanceToSqr(candidate) < start * start) return false;
			owner = candidate;
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return owner != null && following() && !pet.getNavigation().isDone() && pet.distanceToSqr(owner) > stop * stop;
		}

		@Override
		public void start() {
			recalc = 0;
		}

		@Override
		public void stop() {
			owner = null;
			pet.getNavigation().stop();
		}

		@Override
		public void tick() {
			boolean far = pet.shouldTryTeleportToOwner();
			if (!far) pet.getLookControl().setLookAt(owner, 10.0F, pet.getMaxHeadXRot());
			if (--recalc > 0) return;
			recalc = adjustedTickDelay(10);
			if (far) pet.tryToTeleportToOwner();
			else pet.getNavigation().moveTo(owner, speed);
		}
	}

	/** Babies follow the nearest adult of the same invention. */
	static final class FollowParent extends Goal {
		private final DynamicCarrierEntity baby;
		private final double speed;
		private DynamicCarrierEntity parent;
		private int recalc;

		FollowParent(DynamicCarrierEntity baby, double speed) {
			this.baby = baby;
			this.speed = speed;
		}

		@Override
		public boolean canUse() {
			if (!baby.isBaby()) return false;
			List<DynamicCarrierEntity> adults = baby.level().getEntitiesOfClass(DynamicCarrierEntity.class,
					baby.getBoundingBox().inflate(8.0, 4.0, 8.0),
					other -> !other.isBaby() && other.contentName().equals(baby.contentName()));
			DynamicCarrierEntity closest = null;
			double best = Double.MAX_VALUE;
			for (DynamicCarrierEntity adult : adults) {
				double distance = baby.distanceToSqr(adult);
				if (distance < best) {
					best = distance;
					closest = adult;
				}
			}
			if (closest == null || best < 9.0) return false;
			parent = closest;
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			if (!baby.isBaby() || parent == null || !parent.isAlive()) return false;
			double distance = baby.distanceToSqr(parent);
			return distance >= 9.0 && distance <= 256.0;
		}

		@Override
		public void start() {
			recalc = 0;
		}

		@Override
		public void stop() {
			parent = null;
		}

		@Override
		public void tick() {
			if (--recalc > 0) return;
			recalc = adjustedTickDelay(10);
			baby.getNavigation().moveTo(parent, speed);
		}
	}

	/** A boss out of its arena with nothing to fight walks back to the center. */
	static final class ReturnToArena extends Goal {
		private final DynamicCarrierEntity boss;

		ReturnToArena(DynamicCarrierEntity boss) {
			this.boss = boss;
			setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return boss.getTarget() == null && boss.hasHome() && !boss.isWithinHome();
		}

		@Override
		public boolean canContinueToUse() {
			return !boss.getNavigation().isDone() && boss.getTarget() == null;
		}

		@Override
		public void start() {
			var home = boss.getHomePosition();
			boss.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 1.0);
		}
	}
}
