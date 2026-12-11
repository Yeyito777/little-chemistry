package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicEntityObjects;
import com.yeyito.littlechemistry.network.DynamicAssetPayload;
import com.yeyito.littlechemistry.particle.DynamicParticleRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.special.SpecialModelRenderers;

import java.io.IOException;
import java.util.UUID;

/**
 * The runtime's client side, registered once per JVM: content rendering, catalog sync, client live hooks, sounds, fx.
 * Hosts never call this directly; {@link com.yeyito.littlechemistry.host.LcRuntimeClient} does.
 */
public final class RuntimeClientBootstrap {
	private static boolean initialized;

	private RuntimeClientBootstrap() {
	}

	public static synchronized void initialize() {
		if (initialized) return;
		initialized = true;
		MenuScreens.register(com.yeyito.littlechemistry.crafting.DynamicWorkstationMenu.TYPE,
				DynamicWorkstationScreen::new);
		ParticleProviderRegistry.getInstance().register(DynamicParticleRegistry.TYPE,
				(options, level, x, y, z, velocityX, velocityY, velocityZ, random) ->
						new RuntimeCustomParticle(level, options, x, y, z, velocityX, velocityY, velocityZ));
		ClientTickEvents.END_CLIENT_TICK.register(RuntimeTextureStore::tick);
		ClientTickEvents.END_CLIENT_TICK.register(NaturalBlockTextures::tick);
		com.yeyito.littlechemistry.progression.client.ProgressionClient.initialize();
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				com.yeyito.littlechemistry.content.DynamicRegistryAccess.clientJoined(handler.registryAccess()));
		ClientDisconnect.register((net.minecraft.client.Minecraft client) -> com.yeyito.littlechemistry.content.DynamicRegistryAccess.clientLeft());
		com.yeyito.littlechemistry.live.client.LiveClientRuntime.initialize();
		TraitTooltips.register();
		com.yeyito.littlechemistry.modifier.client.ModifierClient.register();
		com.yeyito.littlechemistry.client.weather.WeatherClient.initialize();
		com.yeyito.littlechemistry.mixin.ItemModelsAccessor.littleChemistry$idMapper().put(
				Engine.id("held"),
				DynamicHeldItemModel.Unbaked.MAP_CODEC
		);
		DynamicBlockRigs.initialize();
		BakedBlocks.initialize();
		PlainClient.initialize();
		SpecialModelRenderers.ID_MAPPER.put(
				Engine.id("dynamic"),
				DynamicSpecialItemRenderer.Unbaked.MAP_CODEC
		);
		BlockEntityRenderers.register(
				DynamicContentObjects.BLOCK_ENTITY_TYPE,
				context -> new DynamicBlockEntityRenderer()
		);
		EntityRendererRegistry.register(DynamicEntityObjects.GROUND_CREATURE, DynamicEntityRenderer::new);
		EntityRendererRegistry.register(DynamicEntityObjects.GROUND_MONSTER, DynamicEntityRenderer::new);
		EntityRendererRegistry.register(DynamicEntityObjects.FLYING_CREATURE, DynamicEntityRenderer::new);
		EntityRendererRegistry.register(DynamicEntityObjects.FLYING_MONSTER, DynamicEntityRenderer::new);
		EntityRendererRegistry.register(DynamicEntityObjects.SWIMMING_CREATURE, DynamicEntityRenderer::new);
		EntityRendererRegistry.register(DynamicEntityObjects.SWIMMING_MONSTER, DynamicEntityRenderer::new);
		EntityRendererRegistry.register(DynamicEntityObjects.VEHICLE, DynamicEntityRenderer::new);
		com.yeyito.littlechemistry.client.vehicle.VehicleClient.initialize();
		com.yeyito.littlechemistry.client.ability.AbilityClient.initialize();
		com.yeyito.littlechemistry.client.screen.ScreenClient.initialize();
		DynamicFluidClient.initialize();
		com.yeyito.littlechemistry.client.screenfx.ScreenFxClient.initialize();
		com.yeyito.littlechemistry.client.screenfx.DynamicLights.initialize();
		com.yeyito.littlechemistry.client.npc.NpcClient.register();
		com.yeyito.littlechemistry.client.judge.JudgeClient.register();
		com.yeyito.littlechemistry.client.sound.DynamicSoundClient.initialize();
		com.yeyito.littlechemistry.client.ambience.AtmosphereClient.initialize();
		DynamicEffectIcons.initialize();
		PlayerFormRendering.init();
		DynamicEnchantmentClient.initialize();
		DimensionClient.initialize();
		RenderFxClient.initialize();
		com.yeyito.littlechemistry.art.client.ArtClient.initialize();
		ClientCatalogSync.initialize();
		ClientPlayNetworking.registerGlobalReceiver(DynamicAssetPayload.TYPE,
					(payload, context) -> applyAsset(context.client(), payload));
		ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
				DynamicContentCatalog.clear();
				RuntimeTextureStore.clear(client);
				PlayerFormRendering.clear();
			});
	}

	private static void applyAsset(Minecraft client, DynamicAssetPayload payload) {
		UUID activeServer = ClientCatalogSync.activeServer();
		if (activeServer == null) {
			return;
		}
		try {
			RuntimeTextureStore.accept(client, activeServer, payload.hash(), payload.pngBytes());
		} catch (IOException error) {
			Engine.LOGGER.error("Could not cache Little Chemistry runtime asset {}", payload.hash(), error);
		}
	}
}
