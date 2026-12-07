package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.client.food.FoodTooltip;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.function.Consumer;

/** Tooltip information players need without advanced tooltips (F3+H): durability, and food values as icons. */
@Mixin(ItemStack.class)
public abstract class ItemTooltipInfoMixin {
	/**
	 * Adds the durability line where vanilla puts its advanced-tooltip one, for every damageable item, even undamaged.
	 * Vanilla still adds its own when advanced tooltips are on and the item is damaged, so this one steps aside then.
	 */
	@Inject(method = "addDetailsToTooltip", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/TooltipFlag;isAdvanced()Z"))
	private void littleChemistry$durability(Item.TooltipContext context, TooltipDisplay display, @Nullable Player player,
			TooltipFlag flag, Consumer<Component> builder, CallbackInfo callback) {
		ItemStack stack = (ItemStack) (Object) this;
		if (!stack.isDamageableItem() || !display.shows(DataComponents.DAMAGE)) return;
		if (flag.isAdvanced() && stack.isDamaged()) return;
		builder.accept(Component.translatable("item.durability",
				stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()));
	}

	/** Food rows go where an item's tooltip image goes; items that already have one (bundles) keep theirs. */
	@Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$foodImage(CallbackInfoReturnable<Optional<TooltipComponent>> callback) {
		if (callback.getReturnValue().isEmpty()) {
			Optional<TooltipComponent> food = FoodTooltip.of((ItemStack) (Object) this);
			if (food.isPresent()) callback.setReturnValue(food);
		}
	}
}
