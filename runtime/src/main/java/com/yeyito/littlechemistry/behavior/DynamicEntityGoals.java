package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;

import java.util.EnumSet;
import java.util.Map;

/**
 * One carrier's AI goals for {@link EntityGoalsBehavior}. Every carrier starts with the defaults below; remove the
 * ones the concept does not want and add any vanilla or hand-written {@link Goal}. Goals are created per carrier, so
 * they may keep their own fields. A goal that throws switches the behavior off until it is repaired, and the carrier
 * falls back to its defaults.
 */
public final class DynamicEntityGoals {
	/** The default goals, with their priorities (lower runs first). */
	public enum Default {
		/** 0: swim up in water and lava. */
		FLOAT,
		/** 2: chase and hit the target (neutral and hostile only). */
		MELEE,
		/** 6: random strolling, or random flying for flying mobs. */
		WANDER,
		/** 7: look at nearby players. */
		LOOK_AT_PLAYER,
		/** 8: idle head turning. */
		LOOK_AROUND,
		/** Target 1: whoever hurt it (neutral and hostile only). */
		RETALIATE,
		/** Target 2: the nearest player (hostile only, never once tamed). */
		HUNT_PLAYERS,
		/** Creatures that tame or breed, passive only. 1: run from what hurt it. */
		PANIC,
		/** Pets. 1: sit while its owner ordered it to. */
		SIT,
		/** Pets. 5: follow the owner, teleporting to them when left far behind (follow command only). */
		FOLLOW_OWNER,
		/** Pets (neutral and hostile). Target 1: whoever hurt its owner. */
		DEFEND_OWNER,
		/** Pets (neutral and hostile). Target 2: whatever its owner attacks. */
		ASSIST_OWNER,
		/** Guarding pets. Target 3: hostile mobs within 16 blocks of its post (guard command only). */
		GUARD,
		/** Taming or breeding creatures. 4: follow a player holding its taming (untamed) or breeding items. */
		TEMPT,
		/** Breeding creatures. 3: walk to a partner in love and breed. */
		BREED,
		/** Breeding creatures. 5: babies follow an adult of their kind. */
		FOLLOW_PARENT,
		/** Bosses with an arena. 3: walk back into the arena when out of it with no target. */
		RETURN_TO_ARENA
	}

	private final DynamicGeneratedEntityContext context;
	private final GoalSelector goals;
	private final GoalSelector targets;
	private final Map<Default, Goal> defaults;
	private final DynamicBehavior owner;

	public DynamicEntityGoals(DynamicGeneratedEntityContext context, GoalSelector goals, GoalSelector targets,
			Map<Default, Goal> defaults, DynamicBehavior owner) {
		this.context = context;
		this.goals = goals;
		this.targets = targets;
		this.defaults = defaults;
		this.owner = owner;
	}

	public DynamicGeneratedEntityContext context() { return context; }
	/** A {@code PathfinderMob}: pass it to vanilla goal constructors. */
	public DynamicCarrierEntity entity() { return context.entity(); }
	public ServerLevel level() { return context.level(); }
	public DynamicEntityState state() { return context.state(); }
	public DynamicContentDefinition definition() { return context.definition(); }

	/** Adds a behavior goal, e.g. {@code new TemptGoal(entity(), 1.2, stack -> stack.is(Items.WHEAT), false)}. */
	public void add(int priority, Goal goal) {
		goals.addGoal(priority, guard(goal));
	}

	/** Adds a target-choosing goal, e.g. {@code new NearestAttackableTargetGoal<>(entity(), Monster.class, true)}. */
	public void addTarget(int priority, Goal goal) {
		targets.addGoal(priority, guard(goal));
	}

	public void remove(Default... which) {
		for (Default value : which) {
			Goal goal = defaults.get(value);
			if (goal == null) continue;
			goals.removeGoal(goal);
			targets.removeGoal(goal);
		}
	}

	/** Removes every default goal and target goal; the behavior then builds the whole AI itself. */
	public void removeDefaults() {
		remove(Default.values());
	}

	private Goal guard(Goal goal) {
		if (goal == null) throw new IllegalArgumentException("Goal is required");
		return new Guarded(goal, context.definition(), owner);
	}

	/** Runs a generated goal so that an exception reports and disables the behavior instead of crashing the tick. */
	static final class Guarded extends Goal {
		private final Goal delegate;
		private final DynamicContentDefinition definition;
		private final DynamicBehavior owner;
		private boolean broken;

		Guarded(Goal delegate, DynamicContentDefinition definition, DynamicBehavior owner) {
			this.delegate = delegate;
			this.definition = definition;
			this.owner = owner;
		}

		Goal delegate() {
			return delegate;
		}

		boolean broken() {
			return broken;
		}

		private void fail(Throwable error) {
			if (broken) return;
			broken = true;
			DynamicBehaviorRegistry.goalFailed(definition, owner, error);
		}

		@Override
		public boolean canUse() {
			if (broken) return false;
			try {
				return delegate.canUse();
			} catch (Throwable error) {
				fail(error);
				return false;
			}
		}

		@Override
		public boolean canContinueToUse() {
			if (broken) return false;
			try {
				return delegate.canContinueToUse();
			} catch (Throwable error) {
				fail(error);
				return false;
			}
		}

		@Override
		public boolean isInterruptable() {
			if (broken) return true;
			try {
				return delegate.isInterruptable();
			} catch (Throwable error) {
				fail(error);
				return true;
			}
		}

		@Override
		public void start() {
			if (broken) return;
			try {
				delegate.start();
			} catch (Throwable error) {
				fail(error);
			}
		}

		@Override
		public void stop() {
			try {
				delegate.stop();
			} catch (Throwable error) {
				fail(error);
			}
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			if (broken) return false;
			try {
				return delegate.requiresUpdateEveryTick();
			} catch (Throwable error) {
				fail(error);
				return false;
			}
		}

		@Override
		public void tick() {
			if (broken) return;
			try {
				delegate.tick();
			} catch (Throwable error) {
				fail(error);
			}
		}

		@Override
		public EnumSet<Flag> getFlags() {
			return delegate.getFlags();
		}

		@Override
		public void setFlags(EnumSet<Flag> flags) {
			delegate.setFlags(flags);
		}

		@Override
		public String toString() {
			return delegate.toString();
		}
	}
}
