package com.yeyito.littlechemistry.mixin;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Registers LC's held-model item model type ({@code little_chemistry:held}) beside vanilla's. */
@Mixin(ItemModels.class)
public interface ItemModelsAccessor {
	@Accessor("ID_MAPPER")
	static ExtraCodecs.LateBoundIdMapper<Identifier, MapCodec<? extends ItemModel.Unbaked>> littleChemistry$idMapper() {
		throw new AssertionError();
	}
}
