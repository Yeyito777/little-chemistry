package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.VanillaStation;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla only considers registered brewing reagents; invented recipes accept any. */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBlockEntityMixin {
	@Inject(method = "isBrewable", at = @At("RETURN"), cancellable = true)
	private static void littleChemistry$brewInventedRecipes(ServerLevel level, BrewingStandBlockEntity entity,
			CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValue() || entity.getItem(3).isEmpty()) return;
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null || !manager.belongsTo(level)) return;
		for (int slot = 0; slot < 3; slot++) {
			if (entity.getItem(slot).isEmpty()) continue;
			if (!manager.stations().find(VanillaStation.BREWING,
					List.of(entity.getItem(3), entity.getItem(slot))).isEmpty()) {
				result.setReturnValue(true);
				return;
			}
		}
	}
}
