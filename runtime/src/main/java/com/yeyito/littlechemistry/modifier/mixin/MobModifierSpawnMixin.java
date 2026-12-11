package com.yeyito.littlechemistry.modifier.mixin;

import com.yeyito.littlechemistry.modifier.ModifierEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hosts roll modifiers when a mob finishes spawning. */
@Mixin(Mob.class)
public abstract class MobModifierSpawnMixin {
	@Inject(method = "finalizeSpawn", at = @At("RETURN"))
	private void littleChemistry$modifierSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
			EntitySpawnReason reason, SpawnGroupData data, CallbackInfoReturnable<SpawnGroupData> callback) {
		ModifierEvents.MOB_SPAWNED.invoker().spawned((Mob) (Object) this, level.getLevel(), difficulty, reason);
	}
}
