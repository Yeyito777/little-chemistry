package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.client.InventedProfessionRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(VillagerRenderState.class)
public abstract class VillagerRenderStateMixin implements InventedProfessionRenderState {
	@Unique private Identifier littlechemistry$robe;

	@Override
	public Identifier littlechemistry$robe() {
		return littlechemistry$robe;
	}

	@Override
	public void littlechemistry$setRobe(Identifier robe) {
		littlechemistry$robe = robe;
	}
}
