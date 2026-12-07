package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.RealmCarrierPool;
import net.minecraft.core.IdMap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chunk packets write biome sections that use the global palette with a bit width derived from the biome registry's
 * size when the strategy was made. Realm carriers grow that registry at runtime, so a server and a client could size
 * it differently; both sides use a width for the whole realm id space instead (only sections with more than 8 biomes
 * use it; the disk format does not).
 */
@Mixin(Strategy.class)
public abstract class RealmPaletteMixin {
	@Inject(method = "createForBiomes", at = @At("RETURN"))
	private static <T> void littlechemistry$fixedBiomeWidth(IdMap<T> registry, CallbackInfoReturnable<Strategy<T>> callback) {
		int bits = Mth.ceillog2(Math.max(registry.size(), RealmCarrierPool.BIOME_ID_SPACE));
		((RealmStrategyAccessor) callback.getReturnValue()).littlechemistry$setGlobalBits(bits);
	}
}
