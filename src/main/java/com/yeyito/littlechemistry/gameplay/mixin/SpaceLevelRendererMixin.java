package com.yeyito.littlechemistry.gameplay.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.client.space.SpaceSkyRenderer;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Above the build top, a terrain section entirely past the render-distance fog (which fogs by vertical distance too)
 * would only draw as a flat fog-coloured patch over the planet. Skip exactly those: everything still partly visible
 * draws as usual, and the planet shows wherever the ground has fogged out, so the hand-over starts at the build top.
 */
@Mixin(LevelRenderer.class)
public abstract class SpaceLevelRendererMixin {
	@Unique
	private static final ObjectArrayList<Object> LITTLE_CHEMISTRY$VISIBLE = new ObjectArrayList<>();

	@SuppressWarnings("unchecked")
	@WrapOperation(method = "extractSectionDrawGroups", at = @At(value = "INVOKE",
			target = "Lit/unimi/dsi/fastutil/objects/ObjectArrayList;iterator()Lit/unimi/dsi/fastutil/objects/ObjectListIterator;"))
	private <K> ObjectListIterator<K> littleChemistry$skipFoggedTerrain(ObjectArrayList<K> sections,
			Operation<ObjectListIterator<K>> original) {
		double y = SpaceSkyRenderer.cameraY();
		if (!(y > SpaceAltitude.ATMOSPHERE_START_Y)) return original.call(sections);
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double fogEnd = SpaceSkyRenderer.terrainFogEnd() + 1.0;
		LITTLE_CHEMISTRY$VISIBLE.clear();
		for (K section : sections) {
			if (!(section instanceof SectionRenderDispatcher.RenderSection render) || !fogged(render.getBoundingBox(),
					camera, fogEnd)) {
				LITTLE_CHEMISTRY$VISIBLE.add(section);
			}
		}
		return (ObjectListIterator<K>) LITTLE_CHEMISTRY$VISIBLE.iterator();
	}

	/** Whether every point of the box is at or past the fog end by the shader's cylindrical distance, max(xz, |y|). */
	@Unique
	private static boolean fogged(AABB box, Vec3 camera, double fogEnd) {
		double dx = Math.max(0.0, Math.max(box.minX - camera.x, camera.x - box.maxX));
		double dy = Math.max(0.0, Math.max(box.minY - camera.y, camera.y - box.maxY));
		double dz = Math.max(0.0, Math.max(box.minZ - camera.z, camera.z - box.maxZ));
		return Math.max(Math.sqrt(dx * dx + dz * dz), dy) >= fogEnd;
	}
}
