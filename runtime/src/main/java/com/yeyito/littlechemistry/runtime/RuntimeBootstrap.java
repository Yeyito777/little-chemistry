package com.yeyito.littlechemistry.runtime;

import com.yeyito.littlechemistry.ai.generation.ContentGenerationService;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicEntityObjects;
import com.yeyito.littlechemistry.network.DynamicAssetPayload;
import com.yeyito.littlechemistry.network.DynamicAssetRequestPayload;
import com.yeyito.littlechemistry.network.DynamicContentPayload;
import com.yeyito.littlechemistry.particle.DynamicParticleRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/**
 * Registers the engine once per JVM: carriers, data components, payloads, commands' engine parts, lifecycle hooks.
 * Hosts never call this directly; {@link com.yeyito.littlechemistry.host.LcRuntime} does.
 */
public final class RuntimeBootstrap {
	private static boolean initialized;

	private RuntimeBootstrap() {
	}

	public static synchronized boolean initialized() {
		return initialized;
	}

	/** Idempotent; must run during mod initialization (registries freeze afterwards). */
	public static synchronized void initialize() {
		if (initialized) return;
		initialized = true;
		DynamicContentObjects.register();
		com.yeyito.littlechemistry.trait.DynamicTraits.register();
		com.yeyito.littlechemistry.trait.TraitRuntime.register();
		com.yeyito.littlechemistry.redstone.RedstoneNetwork.register();
		com.yeyito.littlechemistry.trait.TraitCommands.register();
		com.yeyito.littlechemistry.fluid.DynamicFluids.register();
		com.yeyito.littlechemistry.enchantment.DynamicEnchantmentHooks.register();
		com.yeyito.littlechemistry.art.DynamicArt.register();
		com.yeyito.littlechemistry.effect.DynamicEffects.register();
		com.yeyito.littlechemistry.modifier.Modifiers.register();
		com.yeyito.littlechemistry.transport.TransportRuntime.register();
		com.yeyito.littlechemistry.worldgen.NaturalWorldgen.register();
		com.yeyito.littlechemistry.plain.PlainBlocks.register();
		com.yeyito.littlechemistry.progression.ProgressionServer.register();
		com.yeyito.littlechemistry.weather.DynamicWeather.register();
		com.yeyito.littlechemistry.dimension.DynamicDimensions.register();
		com.yeyito.littlechemistry.levelgen.LevelGenerators.register();
		DynamicEntityObjects.register();
		com.yeyito.littlechemistry.vehicle.VehicleNetworking.register();
		com.yeyito.littlechemistry.live.LocalTime.register();
		com.yeyito.littlechemistry.sound.DynamicSoundNetworking.register();
		com.yeyito.littlechemistry.ambience.Atmospheres.register();
		com.yeyito.littlechemistry.ability.AbilityServer.register();
		com.yeyito.littlechemistry.renderfx.DynamicBeams.register();
		com.yeyito.littlechemistry.screen.ScreenServer.register();
		com.yeyito.littlechemistry.crafting.judge.JudgeNetworking.register();
		DynamicParticleRegistry.register();
		com.yeyito.littlechemistry.live.LiveRuntime.initialize();
		com.yeyito.littlechemistry.behavior.ClientCompileClassPath.warmUp();
		com.yeyito.littlechemistry.behavior.CompileJarSnapshots.capture();
		PayloadTypeRegistry.clientboundPlay().registerLarge(
				DynamicContentPayload.TYPE,
				DynamicContentPayload.CODEC,
				DynamicContentPayload.MAX_DEFINITIONS_BYTES + 1024
		);
		PayloadTypeRegistry.clientboundPlay().registerLarge(
				com.yeyito.littlechemistry.network.DynamicContentDeflatedPayload.TYPE,
				com.yeyito.littlechemistry.network.DynamicContentDeflatedPayload.CODEC,
				com.yeyito.littlechemistry.network.DynamicContentDeflatedPayload.MAX_DEFLATED_BYTES
		);
		PayloadTypeRegistry.clientboundPlay().registerLarge(
				com.yeyito.littlechemistry.network.DynamicContentDeltaPayload.TYPE,
				com.yeyito.littlechemistry.network.DynamicContentDeltaPayload.CODEC,
				com.yeyito.littlechemistry.network.DynamicContentDeflatedPayload.MAX_DEFLATED_BYTES
		);
		PayloadTypeRegistry.clientboundPlay().registerLarge(
				DynamicAssetPayload.TYPE,
				DynamicAssetPayload.CODEC,
				com.yeyito.littlechemistry.content.DynamicTextureAsset.MAX_ENCODED_BYTES + 128
		);
		PayloadTypeRegistry.serverboundPlay().register(DynamicAssetRequestPayload.TYPE, DynamicAssetRequestPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(
				com.yeyito.littlechemistry.network.DynamicContentResyncPayload.TYPE,
				com.yeyito.littlechemistry.network.DynamicContentResyncPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(DynamicAssetRequestPayload.TYPE, (payload, context) -> {
			DynamicContentManager manager = DynamicContentManager.active();
			if (manager != null) {
				manager.sendAssets(context.player(), payload.hashes());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.DynamicContentResyncPayload.TYPE,
				(payload, context) -> {
					DynamicContentManager manager = DynamicContentManager.active();
					if (manager != null) manager.resync(context.player(), payload);
				});
		ServerLifecycleEvents.SERVER_STARTED.register(DynamicContentManager::start);
		// Jobs resume in a phase after every default-phase start hook (hosts' managers included) and are suspended
		// in a phase before every stop hook: AI jobs survive server restarts.
		com.yeyito.littlechemistry.ai.generation.GenerationJobs.register();
		com.yeyito.littlechemistry.host.RuntimeCommands.initialize();
		ServerLifecycleEvents.SERVER_STARTING.register(
				com.yeyito.littlechemistry.ai.generation.LiveRepairService::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(
				com.yeyito.littlechemistry.ai.generation.LiveRepairService::stop);
		ServerLifecycleEvents.SERVER_STOPPING.register(ContentGenerationService::cancelForServer);
		ServerLifecycleEvents.SERVER_STOPPED.register(DynamicContentManager::stop);
		com.yeyito.littlechemistry.player.PlayerForms.init();
		com.yeyito.littlechemistry.screenfx.DynamicScreenFx.register();
		com.yeyito.littlechemistry.npc.NpcServer.register();
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			DynamicContentManager manager = DynamicContentManager.active();
			if (manager != null) {
				manager.playerJoined(handler.getPlayer());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			DynamicContentManager manager = DynamicContentManager.active();
			if (manager != null && manager.belongsTo(server)) manager.playerLeft(handler.getPlayer().getUUID());
		});
		Engine.LOGGER.info("Little Chemistry runtime initialized");
	}
}
