package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.LootTableKey;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Remembers each looked-up loot table's id, so invented loot also finds tables without a random sequence. */
@Mixin(ReloadableServerRegistries.Holder.class)
public abstract class LootTableLookupMixin {
	@Inject(method = "getLootTable", at = @At("RETURN"))
	private void littlechemistry$rememberKey(ResourceKey<LootTable> id, CallbackInfoReturnable<LootTable> cir) {
		LootTable table = cir.getReturnValue();
		if (table != LootTable.EMPTY && table instanceof LootTableKey keyed && keyed.littlechemistry$key() == null) {
			keyed.littlechemistry$setKey(id.identifier().toString());
		}
	}
}
