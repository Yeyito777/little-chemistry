package com.yeyito.littlechemistry.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;

/** Read access to a part's cubes and children, so LC armor can rebuild Minecraft's armor model with shaped boxes. */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> littleChemistry$cubes();

	@Accessor("children")
	Map<String, ModelPart> littleChemistry$children();
}
