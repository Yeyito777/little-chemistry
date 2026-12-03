package com.yeyito.littlechemistry.client.food;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.food.FoodHudMath;
import com.yeyito.littlechemistry.network.FoodStatsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * AppleSkin-style additions to the hunger and health bars. The Hud mixin calls in around vanilla's own food and heart
 * drawing, so everything here follows vanilla's rules for free: nothing draws in creative or spectator, with the HUD
 * hidden (F1 or the space ending), or (for the food parts) while riding something whose hearts replace the food bar.
 * Icon positions are recorded from vanilla's own blits so the overlays follow the bar's shaking and bobbing.
 */
public final class FoodHud {
	private static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
	private static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");
	private static final Identifier FOOD_FULL_HUNGER = Identifier.withDefaultNamespace("hud/food_full_hunger");
	private static final Identifier FOOD_HALF_HUNGER = Identifier.withDefaultNamespace("hud/food_half_hunger");
	private static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
	private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
	private static final Identifier HEART_HARDCORE_FULL = Identifier.withDefaultNamespace("hud/heart/hardcore_full");
	private static final Identifier HEART_HARDCORE_HALF = Identifier.withDefaultNamespace("hud/heart/hardcore_half");
	/** Gold outlines around a shank, by quarters of the two saturation one icon holds. */
	static final Identifier[] SATURATION = {
			LittleChemistry.id("hud/saturation_1"), LittleChemistry.id("hud/saturation_2"),
			LittleChemistry.id("hud/saturation_3"), LittleChemistry.id("hud/saturation_4")
	};
	private static final int EXHAUSTION_COLOR = 0x48FFFFFF;
	private static final int ICONS = 10;

	private static boolean synced;
	private static float saturation;
	private static float exhaustion;
	private static boolean naturalRegeneration = true;

	private static int foodRight;
	private static final int[] FOOD_Y = new int[ICONS];
	private static boolean recordingFood;

	private static int[] heartX = new int[0];
	private static int[] heartY = new int[0];
	private static int nextHeart = -1;

	private FoodHud() {
	}

	static void accept(Minecraft minecraft, FoodStatsPayload payload) {
		synced = true;
		saturation = payload.saturation();
		exhaustion = payload.exhaustion();
		naturalRegeneration = payload.naturalRegeneration();
		// Vanilla's own bar shakes when saturation reaches zero, so keep the client's copy current too.
		if (minecraft.player != null) minecraft.player.getFoodData().setSaturation(saturation);
	}

	static void reset() {
		synced = false;
		saturation = 0.0F;
		exhaustion = 0.0F;
		naturalRegeneration = true;
	}

	/** Without the server half, vanilla's occasionally sent saturation is the best there is. */
	private static float saturation(Player player) {
		return synced ? saturation : player.getFoodData().getSaturationLevel();
	}

	/** Food in hand that eating would apply right now: main hand first, like using an item. */
	private static @Nullable FoodProperties heldFood(Player player) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			FoodProperties food = stack.get(DataComponents.FOOD);
			if (food != null && stack.has(DataComponents.CONSUMABLE)) {
				return player.canEat(food.canAlwaysEat()) ? food : null;
			}
		}
		return null;
	}

	private static int flashColor() {
		return ARGB.white(FoodHudMath.flashAlpha(Util.getMillis()));
	}

	// Food bar

	/** Before vanilla's icons: start recording positions and lay the exhaustion bar underneath. */
	public static void beginFood(GuiGraphicsExtractor graphics, int yLineBase, int xRight) {
		foodRight = xRight;
		Arrays.fill(FOOD_Y, yLineBase);
		recordingFood = true;
		if (!synced) return;
		int width = Math.round(FoodHudMath.exhaustionFraction(exhaustion) * (ICONS * 8 + 1));
		if (width > 0) graphics.fill(xRight - width, yLineBase, xRight, yLineBase + 9, EXHAUSTION_COLOR);
	}

	/** Every vanilla food blit passes through here; the icon's index follows from its x. */
	public static void foodIconDrawn(int x, int y) {
		if (!recordingFood) return;
		int icon = (foodRight - 9 - x) / 8;
		if (icon >= 0 && icon < ICONS) FOOD_Y[icon] = y;
	}

	/** After vanilla's icons: the saturation outline, then the flashing preview of the held food. */
	public static void endFood(GuiGraphicsExtractor graphics, Player player) {
		recordingFood = false;
		int food = player.getFoodData().getFoodLevel();
		float current = saturation(player);
		FoodProperties held = heldFood(player);
		int foodAfter = held == null ? food : FoodHudMath.foodAfterEating(food, held.nutrition());
		float saturationAfter = held == null ? current
				: FoodHudMath.saturationAfterEating(food, current, held.nutrition(), held.saturation());
		boolean hunger = player.hasEffect(MobEffects.HUNGER);
		int flash = flashColor();
		for (int icon = 0; icon < ICONS; icon++) {
			int x = foodRight - icon * 8 - 9;
			int y = FOOD_Y[icon];
			FoodHudMath.Fill now = FoodHudMath.fill(food, icon);
			FoodHudMath.Fill after = FoodHudMath.fill(foodAfter, icon);
			if (after.ordinal() > now.ordinal()) {
				Identifier sprite = after == FoodHudMath.Fill.FULL
						? hunger ? FOOD_FULL_HUNGER : FOOD_FULL
						: hunger ? FOOD_HALF_HUNGER : FOOD_HALF;
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 9, 9, flash);
			}
			int quarters = FoodHudMath.saturationQuarters(current, icon);
			if (quarters > 0) graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SATURATION[quarters - 1], x, y, 9, 9);
			int quartersAfter = FoodHudMath.saturationQuarters(saturationAfter, icon);
			if (quartersAfter > quarters) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SATURATION[quartersAfter - 1], x, y, 9, 9, flash);
			}
		}
	}

	// Hearts

	/** Before vanilla's hearts: size the position table; containers are drawn from the last index down. */
	public static void beginHearts(float maxHealth, int absorption) {
		int count = Mth.ceil(maxHealth / 2.0F) + Mth.ceil(absorption / 2.0F);
		if (heartX.length != count) {
			heartX = new int[count];
			heartY = new int[count];
		}
		nextHeart = count - 1;
	}

	/** The first blit of each heart is its container. */
	public static void heartDrawn(Identifier sprite, int x, int y) {
		if (nextHeart < 0 || !sprite.getPath().startsWith("hud/heart/container")) return;
		heartX[nextHeart] = x;
		heartY[nextHeart] = y;
		nextHeart--;
	}

	/** After vanilla's hearts: flash the health the held food would let natural regeneration restore. */
	public static void endHearts(GuiGraphicsExtractor graphics, Player player, float maxHealth, int currentHealth) {
		nextHeart = -1;
		FoodProperties held = heldFood(player);
		// Peaceful heals on its own and would make the estimate meaningless.
		if (held == null || player.level().getDifficulty() == Difficulty.PEACEFUL) return;
		int food = player.getFoodData().getFoodLevel();
		float current = saturation(player);
		int foodAfter = FoodHudMath.foodAfterEating(food, held.nutrition());
		float saturationAfter = FoodHudMath.saturationAfterEating(food, current, held.nutrition(), held.saturation());
		float health = player.getHealth();
		float gain = FoodHudMath.estimateHealthGain(health, player.getMaxHealth(), foodAfter, saturationAfter,
				synced ? exhaustion : 0.0F, naturalRegeneration);
		int healthContainers = Math.min(Mth.ceil(maxHealth / 2.0F), heartX.length);
		int endHalves = Math.min(Mth.ceil(health + gain), healthContainers * 2);
		if (endHalves <= currentHealth) return;
		boolean hardcore = player.level().getLevelData().isHardcore();
		int flash = flashColor();
		for (int container = currentHealth / 2; container * 2 < endHalves; container++) {
			boolean full = endHalves >= container * 2 + 2;
			Identifier sprite = full
					? hardcore ? HEART_HARDCORE_FULL : HEART_FULL
					: hardcore ? HEART_HARDCORE_HALF : HEART_HALF;
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, heartX[container], heartY[container], 9, 9, flash);
		}
	}
}
