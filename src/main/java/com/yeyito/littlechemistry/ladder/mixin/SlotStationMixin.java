package com.yeyito.littlechemistry.ladder.mixin;

import com.yeyito.littlechemistry.ladder.StationGate;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A crafting result stays put until its station's work is done. Injected into {@link Slot#mayPickup} rather than
 * overriding it in {@link ResultSlot}, so other mods' (and the judge's) result-slot rules compose with it as long as
 * an override calls {@code super.mayPickup}.
 */
@Mixin(Slot.class)
public abstract class SlotStationMixin {
	@Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$waitForStationWork(Player player, CallbackInfoReturnable<Boolean> callback) {
		if ((Object) this instanceof ResultSlot
				&& !StationGate.mayTake(((ResultSlotAccessor) this).littleChemistry$craftSlots())) {
			callback.setReturnValue(false);
		}
	}
}
