package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.entity.ai.goal.Goal;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicEntityGoalsTest {
	private static final String GOALS_SOURCE = """
			import com.yeyito.littlechemistry.behavior.*;
			import net.minecraft.world.entity.ai.goal.Goal;
			import net.minecraft.world.entity.ai.goal.PanicGoal;

			public final class GeneratedBehaviorImpl implements EntityGoalsBehavior {
			    public GeneratedBehaviorImpl() {}
			    @Override public void entityGoals(DynamicEntityGoals goals) {
			        goals.remove(DynamicEntityGoals.Default.WANDER, DynamicEntityGoals.Default.LOOK_AROUND);
			        goals.add(1, new PanicGoal(goals.entity(), 1.4));
			        goals.add(5, new Sit(goals));
			    }
			    static final class Sit extends Goal {
			        private final DynamicEntityGoals goals;
			        private int ticks;
			        Sit(DynamicEntityGoals goals) { this.goals = goals; }
			        @Override public boolean canUse() { return goals.state().getBoolean("sitting", false); }
			        @Override public void tick() { ticks++; }
			    }
			}
			""";

	@Test
	void goalsBehaviorWithItsOwnStatefulGoalCompiles() {
		DynamicBehavior behavior = DynamicBehaviorCompiler.compile(GOALS_SOURCE).instantiate();
		assertTrue(behavior instanceof EntityGoalsBehavior);
		assertTrue(DynamicBehaviorSource.capabilities(GOALS_SOURCE).contains(DynamicBehaviorCapability.ENTITY_GOALS));
	}

	@Test
	void aThrowingGeneratedGoalStopsInsteadOfCrashingTheTick() {
		Goal throwing = new Goal() {
			@Override public boolean canUse() {
				throw new IllegalStateException("generated bug");
			}
			@Override public void tick() {
				throw new IllegalStateException("generated bug");
			}
		};
		throwing.setFlags(EnumSet.of(Goal.Flag.MOVE));
		DynamicEntityGoals.Guarded guarded = new DynamicEntityGoals.Guarded(throwing, null, null);

		assertEquals(EnumSet.of(Goal.Flag.MOVE), guarded.getFlags());
		assertFalse(guarded.canUse());
		assertTrue(guarded.broken());
		guarded.tick();
		assertFalse(guarded.canContinueToUse());
	}

	@Test
	void aHealthyGoalIsDelegatedUnchanged() {
		int[] ticks = new int[1];
		Goal counting = new Goal() {
			@Override public boolean canUse() { return true; }
			@Override public void tick() { ticks[0]++; }
		};
		DynamicEntityGoals.Guarded guarded = new DynamicEntityGoals.Guarded(counting, null, null);
		assertTrue(guarded.canUse());
		guarded.start();
		guarded.tick();
		guarded.tick();
		assertEquals(2, ticks[0]);
		assertFalse(guarded.broken());
	}
}
