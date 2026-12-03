package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.client.space.SpaceSkyRenderer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * High above the build top every terrain section is beyond the render-distance fog (it fogs by vertical distance too)
 * and would draw as a flat fog-coloured patch over the planet. Skip it there: nothing visible is lost.
 */
@Mixin(LevelRenderer.class)
public abstract class SpaceLevelRendererMixin {
	@WrapOperation(method = "extractSectionDrawGroups", at = @At(value = "INVOKE",
			target = "Lit/unimi/dsi/fastutil/objects/ObjectArrayList;iterator()Lit/unimi/dsi/fastutil/objects/ObjectListIterator;"))
	private <K> ObjectListIterator<K> littleChemistry$skipFoggedTerrain(ObjectArrayList<K> sections,
			Operation<ObjectListIterator<K>> original) {
		Minecraft minecraft = Minecraft.getInstance();
		double y = SpaceSkyRenderer.cameraY();
		if (minecraft.level != null && y > minecraft.level.getMaxY() + 1
				&& y - (minecraft.level.getMaxY() + 1) > minecraft.options.getEffectiveRenderDistance() * 16 + 8) {
			return ObjectLists.<K>emptyList().listIterator();
		}
		return original.call(sections);
	}
}
