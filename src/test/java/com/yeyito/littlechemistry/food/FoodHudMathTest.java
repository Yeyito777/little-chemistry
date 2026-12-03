package com.yeyito.littlechemistry.food;

import org.junit.jupiter.api.Test;

import static com.yeyito.littlechemistry.food.FoodHudMath.Fill.FULL;
import static com.yeyito.littlechemistry.food.FoodHudMath.Fill.HALF;
import static com.yeyito.littlechemistry.food.FoodHudMath.Fill.NONE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FoodHudMathTest {
	@Test
	void pointsBecomeIcons() {
		assertEquals(0, FoodHudMath.icons(0));
		assertEquals(0, FoodHudMath.icons(-3));
		assertEquals(1, FoodHudMath.icons(1));
		assertEquals(1, FoodHudMath.icons(2));
		assertEquals(3, FoodHudMath.icons(5));
		assertEquals(10, FoodHudMath.icons(20));
		// Golden carrot saturation: 14.4 needs a partial eighth icon.
		assertEquals(8, FoodHudMath.icons(14.4F));
		assertEquals(1, FoodHudMath.icons(0.1F));
	}

	@Test
	void hungerIconsFillTwoPointsEach() {
		// Bread restores 5 hunger: two full shanks and a half.
		assertEquals(FULL, FoodHudMath.fill(5, 0));
		assertEquals(FULL, FoodHudMath.fill(5, 1));
		assertEquals(HALF, FoodHudMath.fill(5, 2));
		assertEquals(NONE, FoodHudMath.fill(5, 3));
		assertEquals(NONE, FoodHudMath.fill(0, 0));
	}

	@Test
	void saturationOutlinesFillByQuarters() {
		// Bread's 6 saturation: three whole outlines.
		assertEquals(4, FoodHudMath.saturationQuarters(6.0F, 2));
		assertEquals(0, FoodHudMath.saturationQuarters(6.0F, 3));
		// Steak's 12.8: six whole, then 0.8 of the seventh's two, rounded up to two quarters.
		assertEquals(4, FoodHudMath.saturationQuarters(12.8F, 5));
		assertEquals(2, FoodHudMath.saturationQuarters(12.8F, 6));
		// Golden carrot's 14.4: 0.4 left for the eighth, one quarter.
		assertEquals(1, FoodHudMath.saturationQuarters(14.4F, 7));
		assertEquals(3, FoodHudMath.saturationQuarters(1.5F, 0));
		assertEquals(0, FoodHudMath.saturationQuarters(0.0F, 0));
	}

	@Test
	void oversizedValuesCollapseToACount() {
		assertEquals("12", FoodHudMath.iconCount(24));
		assertEquals("12.5", FoodHudMath.iconCount(25));
		assertEquals("14.4", FoodHudMath.iconCount(28.8F));
	}

	@Test
	void eatingCapsFoodAtTwentyAndSaturationAtTheNewFoodLevel() {
		assertEquals(15, FoodHudMath.foodAfterEating(10, 5));
		assertEquals(20, FoodHudMath.foodAfterEating(19, 8));
		assertEquals(6.0F, FoodHudMath.saturationAfterEating(10, 0.0F, 5, 6.0F));
		assertEquals(13.8F, FoodHudMath.saturationAfterEating(18, 1.0F, 8, 12.8F), 1.0E-5F);
		// One hunger point of a very saturating food on an empty stomach: saturation stops at the food level.
		assertEquals(4.0F, FoodHudMath.saturationAfterEating(3, 3.0F, 1, 9.6F));
		assertEquals(20.0F, FoodHudMath.saturationAfterEating(20, 19.0F, 4, 9.6F));
	}

	@Test
	void exhaustionIsAShareOfTheNextDrop() {
		assertEquals(0.0F, FoodHudMath.exhaustionFraction(0));
		assertEquals(0.5F, FoodHudMath.exhaustionFraction(2));
		assertEquals(1.0F, FoodHudMath.exhaustionFraction(7));
		assertEquals(0.0F, FoodHudMath.exhaustionFraction(-1));
	}

	@Test
	void regenerationNeedsTheRuleAHurtPlayerAndEnoughFood() {
		assertEquals(0.0F, FoodHudMath.estimateHealthGain(10, 20, 20, 5, 0, false));
		assertEquals(0.0F, FoodHudMath.estimateHealthGain(20, 20, 20, 5, 0, true));
		assertEquals(0.0F, FoodHudMath.estimateHealthGain(10, 20, 17, 0, 0, true));
		// 18 food, no saturation: one heal costs six exhaustion, which drops food to 17 and ends it.
		assertEquals(1.0F, FoodHudMath.estimateHealthGain(10, 20, 18, 0, 0, true));
		// Never more than the missing health.
		assertEquals(0.5F, FoodHudMath.estimateHealthGain(19.5F, 20, 20, 20, 0, true));
	}

	@Test
	void regenerationEstimateMatchesVanillaTicks() {
		float[] healths = {1.0F, 7.5F, 15.0F, 19.0F};
		float[] saturations = {0.0F, 0.3F, 1.0F, 2.5F, 5.0F, 6.0F, 9.6F, 13.8F, 20.0F};
		float[] exhaustions = {0.0F, 1.5F, 3.99F, 4.0F, 4.2F, 7.0F};
		int checked = 0;
		for (float health : healths) {
			for (int food = 14; food <= 20; food++) {
				for (float saturation : saturations) {
					if (saturation > food) continue;
					for (float exhaustion : exhaustions) {
						float expected = simulate(health, 20.0F, food, saturation, exhaustion);
						float estimate = FoodHudMath.estimateHealthGain(health, 20.0F, food, saturation, exhaustion, true);
						assertEquals(expected, estimate, 1.0E-3F,
								"health " + health + " food " + food + " sat " + saturation + " exh " + exhaustion);
						checked++;
					}
				}
			}
		}
		assertTrue(checked > 500);
	}

	/** FoodData.tick for a player who stands still, run until regeneration stops. */
	private static float simulate(float health, float maxHealth, int food, float saturation, float exhaustion) {
		float start = health;
		int timer = 0;
		int idle = 0;
		for (int tick = 0; tick < 200_000 && idle < 400 && health < maxHealth; tick++) {
			float before = health;
			if (exhaustion > 4.0F) {
				exhaustion -= 4.0F;
				if (saturation > 0.0F) saturation = Math.max(saturation - 1.0F, 0.0F);
				else food = Math.max(food - 1, 0);
			}
			if (saturation > 0.0F && health < maxHealth && food >= 20) {
				if (++timer >= 10) {
					float spent = Math.min(saturation, 6.0F);
					health = Math.min(health + spent / 6.0F, maxHealth);
					exhaustion = Math.min(exhaustion + spent, 40.0F);
					timer = 0;
				}
			} else if (food >= 18 && health < maxHealth) {
				if (++timer >= 80) {
					health = Math.min(health + 1.0F, maxHealth);
					exhaustion = Math.min(exhaustion + 6.0F, 40.0F);
					timer = 0;
				}
			} else {
				timer = 0;
			}
			idle = health == before ? idle + 1 : 0;
		}
		return health - start;
	}

	@Test
	void previewFlashStaysVisibleButFaint() {
		for (long millis = 0; millis < 2400; millis += 37) {
			float alpha = FoodHudMath.flashAlpha(millis);
			assertTrue(alpha >= 0.2F && alpha <= 0.85F + 1.0E-6F);
		}
	}
}
