package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.KeptBlockContents;
import net.minecraft.ChatFormatting;
import com.yeyito.littlechemistry.live.LiveContentHooks;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** Live features' {@code tooltip(...)} lines follow the item's own lines on every generated stack (any carrier). */
@Mixin(ItemStack.class)
abstract class LiveTooltipMixin {
	@Inject(method = "addDetailsToTooltip", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/world/item/Item;appendHoverText(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/item/component/TooltipDisplay;Ljava/util/function/Consumer;Lnet/minecraft/world/item/TooltipFlag;)V"))
	private void littleChemistry$liveTooltip(Item.TooltipContext context, TooltipDisplay display, @Nullable Player player,
			TooltipFlag flag, Consumer<Component> builder, CallbackInfo callback) {
		if (DynamicContentObjects.CONTENT_ID == null) return;
		Identifier content = ((ItemStack) (Object) this).get(DynamicContentObjects.CONTENT_ID);
		if (content == null) return;
		if (KeptBlockContents.STATE != null && ((ItemStack) (Object) this).has(KeptBlockContents.STATE)) {
			builder.accept(Component.literal("Keeps its contents").withStyle(ChatFormatting.GRAY));
		}
		LiveContentHooks.tooltip(content.getPath(), (ItemStack) (Object) this, builder, flag.isAdvanced());
	}
}
