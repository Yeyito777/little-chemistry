package com.yeyito.littlechemistry.client.food;

import com.yeyito.littlechemistry.food.FoodHudMath;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.Optional;

/** Hunger and saturation an item restores, shown as icon rows under its name. */
public record FoodTooltip(int nutrition, float saturation) implements TooltipComponent {
	/** Any item with food values gets the rows, invented foods included, unless its tooltip hides food. */
	public static Optional<TooltipComponent> of(ItemStack stack) {
		FoodProperties food = stack.get(DataComponents.FOOD);
		if (food == null) return Optional.empty();
		if (!stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT).shows(DataComponents.FOOD)) {
			return Optional.empty();
		}
		if (FoodHudMath.icons(food.nutrition()) == 0 && FoodHudMath.icons(food.saturation()) == 0) {
			return Optional.empty();
		}
		return Optional.of(new FoodTooltip(food.nutrition(), food.saturation()));
	}
}
