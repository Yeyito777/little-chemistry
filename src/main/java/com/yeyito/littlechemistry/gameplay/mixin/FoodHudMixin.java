package com.yeyito.littlechemistry.gameplay.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.yeyito.littlechemistry.client.food.FoodHud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks the food overlays into vanilla's own hunger-bar and heart drawing, so they only appear where vanilla draws
 * those bars, and watches vanilla's blits to learn where each (possibly shaking) icon landed.
 */
@Mixin(Hud.class)
public abstract class FoodHudMixin {
	private static final String BLIT_SPRITE = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite("
			+ "Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V";

	@Inject(method = "extractFood", at = @At("HEAD"))
	private void littleChemistry$beginFood(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight,
			CallbackInfo callback) {
		FoodHud.beginFood(graphics, yLineBase, xRight);
	}

	@WrapOperation(method = "extractFood", at = @At(value = "INVOKE", target = BLIT_SPRITE))
	private void littleChemistry$foodIcon(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite,
			int x, int y, int width, int height, Operation<Void> original) {
		original.call(graphics, pipeline, sprite, x, y, width, height);
		FoodHud.foodIconDrawn(x, y);
	}

	@Inject(method = "extractFood", at = @At("TAIL"))
	private void littleChemistry$endFood(GuiGraphicsExtractor graphics, Player player, int yLineBase, int xRight,
			CallbackInfo callback) {
		FoodHud.endFood(graphics, player);
	}

	@Inject(method = "extractHearts", at = @At("HEAD"))
	private void littleChemistry$beginHearts(GuiGraphicsExtractor graphics, Player player, int xLeft, int yLineBase,
			int healthRowHeight, int heartOffsetIndex, float maxHealth, int currentHealth, int oldHealth,
			int absorption, boolean blink, CallbackInfo callback) {
		FoodHud.beginHearts(maxHealth, absorption);
	}

	@WrapOperation(method = "extractHeart", at = @At(value = "INVOKE", target = BLIT_SPRITE))
	private void littleChemistry$heart(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite,
			int x, int y, int width, int height, Operation<Void> original) {
		original.call(graphics, pipeline, sprite, x, y, width, height);
		FoodHud.heartDrawn(sprite, x, y);
	}

	@Inject(method = "extractHearts", at = @At("TAIL"))
	private void littleChemistry$endHearts(GuiGraphicsExtractor graphics, Player player, int xLeft, int yLineBase,
			int healthRowHeight, int heartOffsetIndex, float maxHealth, int currentHealth, int oldHealth,
			int absorption, boolean blink, CallbackInfo callback) {
		FoodHud.endHearts(graphics, player, maxHealth, currentHealth);
	}
}
