package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import com.yeyito.littlechemistry.mixin.FogRendererAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** Client half of generated fluids: their fluid models, atlas artwork, fog, and the screen tint when submerged. */
public final class DynamicFluidClient {
	private DynamicFluidClient() {
	}

	public static void initialize() {
		for (int slot = 0; slot < DynamicFluidSpec.SLOTS; slot++) {
			FluidRenderingRegistry.register(DynamicFluids.source(slot), DynamicFluids.flowing(slot),
					new FluidModel.Unbaked(new Material(DynamicFluidTextures.stillSprite(slot), true),
							new Material(DynamicFluidTextures.flowSprite(slot), true), null, null));
		}
		ClientTickEvents.END_CLIENT_TICK.register(DynamicFluidTextures::tick);
		FogRendererAccessor.littleChemistry$environments().addFirst(new Fog());
		HudElementRegistry.addFirst(LittleChemistry.id("generated_fluid_overlay"), DynamicFluidClient::drawOverlay);
	}

	/** The generated fluid the camera is inside (below its surface), or null. */
	static @Nullable DynamicFluidSpec cameraFluid(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null || client.gameRenderer == null) return null;
		Camera camera = client.gameRenderer.mainCamera();
		if (camera == null || camera.entity() == null) return null;
		Vec3 position = camera.position();
		BlockPos block = BlockPos.containing(position);
		FluidState state = level.getFluidState(block);
		int slot = DynamicFluids.slotOf(state.getType());
		if (slot < 0) return null;
		DynamicFluidSpec spec = DynamicFluids.spec(slot);
		if (spec == null || position.y >= block.getY() + state.getHeightForCamera(level, block)) return null;
		return spec;
	}

	private static void drawOverlay(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		if (client.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) return;
		DynamicFluidSpec spec = cameraFluid(client);
		if (spec == null) return;
		int alpha = Math.round(Math.min(0.75F, 0.2F + 6.0F / (spec.fogDistance() + 8.0F)) * 255.0F);
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | spec.fogColor());
	}

	/** Fog in the fluid's colour out to its {@code fogDistance}; ahead of vanilla's environments in the list. */
	private static final class Fog extends FogEnvironment {
		private @Nullable DynamicFluidSpec current;

		@Override
		public boolean isApplicable(@Nullable FogType fogType, Entity entity) {
			if (fogType == FogType.WATER || fogType == FogType.LAVA || fogType == FogType.POWDER_SNOW) return false;
			current = cameraFluid(Minecraft.getInstance());
			return current != null;
		}

		@Override
		public Vector3fc getBaseColor(ClientLevel level, Camera camera, int renderDistance, float partialTicks) {
			DynamicFluidSpec spec = current;
			return ARGB.vector3fFromRGB24(spec == null ? 0 : spec.fogColor());
		}

		@Override
		public void setupFog(FogData fog, Camera camera, ClientLevel level, float renderDistance, DeltaTracker deltaTracker) {
			DynamicFluidSpec spec = current;
			float distance = spec == null ? renderDistance : Math.min(renderDistance, spec.fogDistance());
			if (camera.entity().isSpectator()) {
				fog.environmentalStart = -8.0F;
				fog.environmentalEnd = Math.max(distance, renderDistance * 0.5F);
			} else {
				fog.environmentalStart = distance < 4.0F ? 0.0F : -8.0F;
				fog.environmentalEnd = distance;
			}
			fog.skyEnd = fog.environmentalEnd;
			fog.cloudEnd = fog.environmentalEnd;
		}
	}
}
