package com.yeyito.littlechemistry.mixin;

import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Lets generated fluids add their fog environment ahead of vanilla's. */
@Mixin(FogRenderer.class)
public interface FogRendererAccessor {
	@Accessor("FOG_ENVIRONMENTS")
	static List<FogEnvironment> littleChemistry$environments() {
		throw new AssertionError();
	}
}
