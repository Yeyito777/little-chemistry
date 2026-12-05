package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.LootTableKey;
import com.yeyito.littlechemistry.progression.ProgressionLoot;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/** Invented loot rolls with every table roll (see ProgressionLoot). */
@Mixin(LootTable.class)
public abstract class LootTableProgressionMixin implements LootTableKey {
	@Shadow @Final private Optional<Identifier> randomSequence;
	@Shadow @Final private List<LootPool> pools;
	@Unique private String littlechemistry$key;

	@Override
	public String littlechemistry$key() {
		if (littlechemistry$key != null) return littlechemistry$key;
		return randomSequence.map(Identifier::toString).orElse(null);
	}

	@Override
	public void littlechemistry$setKey(String key) {
		littlechemistry$key = key;
	}

	@Inject(method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V",
			at = @At("HEAD"), cancellable = true)
	private void littlechemistry$replaceRoll(LootContext context, Consumer<ItemStack> output, CallbackInfo ci) {
		String key = littlechemistry$key();
		if (key != null && ProgressionLoot.replace(key, pools, context, output)) ci.cancel();
	}

	@Inject(method = "getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V",
			at = @At("TAIL"))
	private void littlechemistry$addRoll(LootContext context, Consumer<ItemStack> output, CallbackInfo ci) {
		String key = littlechemistry$key();
		if (key != null) ProgressionLoot.add(key, context, output);
	}
}
