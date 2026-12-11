package com.yeyito.littlechemistry.mixin.judge;

import com.yeyito.littlechemistry.client.judge.JudgeClient;
import com.yeyito.littlechemistry.crafting.AiRecipeMenuAccess;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every Make Recipe click carries the request typed for that menu, sent just before the click. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MakeRecipeRequestMixin {
	@Inject(method = "handleInventoryButtonClick", at = @At("HEAD"))
	private void littleChemistry$sendRequest(int containerId, int buttonId, CallbackInfo callback) {
		if (buttonId == AiRecipeMenuAccess.MAKE_RECIPE_BUTTON_ID) JudgeClient.sendDraft(containerId);
	}
}
