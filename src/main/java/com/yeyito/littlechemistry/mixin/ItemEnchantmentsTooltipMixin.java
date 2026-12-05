package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.enchantment.DynamicEnchantments;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** A deleted generated enchantment left on an item (a freed carrier) is not listed in its tooltip. */
@Mixin(ItemEnchantments.class)
public abstract class ItemEnchantmentsTooltipMixin {
	@Shadow @Final private Object2IntOpenHashMap<Holder<Enchantment>> enchantments;

	@Inject(method = "addToTooltip", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$hideUnbound(Item.TooltipContext context, Consumer<Component> consumer, TooltipFlag flag,
			DataComponentGetter components, CallbackInfo callback) {
		boolean unbound = false;
		for (Holder<Enchantment> holder : enchantments.keySet()) unbound |= DynamicEnchantments.isUnboundCarrier(holder);
		if (!unbound) return;
		ItemEnchantments.Mutable visible = new ItemEnchantments.Mutable((ItemEnchantments) (Object) this);
		visible.removeIf(DynamicEnchantments::isUnboundCarrier);
		visible.toImmutable().addToTooltip(context, consumer, flag, components);
		callback.cancel();
	}
}
