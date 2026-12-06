package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Server lifecycle of journaled AI jobs ({@link GenerationJob}): suspends them when the server stops and resumes them
 * when it starts, each through the manager that owns its kind. Also delivers resume news to requesters who are not
 * online at the moment it happens (a restart usually resumes jobs before anyone has rejoined).
 */
public final class GenerationJobs {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/jobs");
	private static final Map<UUID, List<Notice>> WAITING = new ConcurrentHashMap<>();

	private record Notice(Component message, BooleanSupplier stillTrue) {
	}

	private GenerationJobs() {
	}

	/**
	 * Registers the lifecycle hooks. Call after the content and crafting managers' own start hooks, so jobs resume
	 * against loaded content, and before their stop hooks, so jobs are suspended before anything cancels them.
	 */
	public static void register() {
		unlinkDedicatedServerJobs();
		ServerLifecycleEvents.SERVER_STARTED.register(GenerationJobs::resume);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> GenerationJob.suspendAll());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAITING.clear());
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> deliver(handler.getPlayer()));
	}

	/**
	 * A dedicated server opens its world after mods initialize: drop job-workspace links there first, or Minecraft
	 * refuses to start a world a stop or crash left with jobs in flight ("Found forbidden symlinks").
	 */
	private static void unlinkDedicatedServerJobs() {
		net.fabricmc.loader.api.FabricLoader loader = net.fabricmc.loader.api.FabricLoader.getInstance();
		if (loader.getEnvironmentType() != net.fabricmc.api.EnvType.SERVER) return;
		GenerationWorkspace.linksDroppedBeforeWorldOpens = true;
		java.nio.file.Path directory = loader.getGameDir();
		String level = "world";
		java.nio.file.Path properties = directory.resolve("server.properties");
		try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(properties)) {
			java.util.Properties values = new java.util.Properties();
			values.load(reader);
			level = values.getProperty("level-name", level);
		} catch (java.io.IOException | RuntimeException missing) {
			// Minecraft's default world name.
		}
		GenerationWorkspace.unlinkJobsBeforeWorldOpens(
				directory.resolve(level).resolve("little-chemistry").resolve("generation-workspace"));
	}

	/** Suspends every running job; the stop hooks of their managers then leave them be. */
	public static void suspendAll() {
		GenerationJob.suspendAll();
	}

	private static void resume(MinecraftServer server) {
		List<GenerationJob> journaled = GenerationJob.load(GenerationJob.directory(server));
		if (journaled.isEmpty()) return;
		LOGGER.info("Resuming {} AI job(s) left running by the last server stop", journaled.size());
		List<GenerationJob> left = journaled;
		AiCraftingManager crafting = AiCraftingManager.active();
		if (crafting != null) left = crafting.resumeJournaledJobs(left);
		List<GenerationJob> unknown = new ArrayList<>();
		for (GenerationJob job : left) {
			try {
				switch (job.kind()) {
					case "content" -> ContentGenerationService.resume(server, job);
					case "repair" -> LiveRepairService.resume(server, job);
					default -> unknown.add(job);
				}
			} catch (RuntimeException unreadable) {
				LOGGER.error("Could not resume {}; dropping it", job, unreadable);
				giveUp(server, job, Component.literal("[Little Chemistry] Something the AI was making before the "
						+ "server restarted could not be carried on.").withStyle(net.minecraft.ChatFormatting.RED));
			}
		}
		for (GenerationJob job : unknown) {
			LOGGER.warn("No manager resumes {} (crafting manager {}); dropping it", job,
					crafting == null ? "not loaded" : "loaded");
			job.finish();
		}
	}

	/** Drops a journaled job that can no longer run and tells its requesters, now or when they next join. */
	public static void giveUp(MinecraftServer server, GenerationJob job, Component message) {
		LOGGER.info("Dropping {}: {}", job, message.getString());
		job.finish();
		tell(server, job.requesters(), message, () -> true);
	}

	/**
	 * Tells each requester now if online, else when they next join while {@code stillTrue} holds (e.g. the job is still
	 * running). Server thread.
	 */
	public static void tell(MinecraftServer server, Collection<UUID> requesters, Component message,
			BooleanSupplier stillTrue) {
		for (UUID requester : requesters) {
			ServerPlayer player = server.getPlayerList().getPlayer(requester);
			if (player != null) player.sendSystemMessage(message);
			else WAITING.computeIfAbsent(requester, ignored -> new ArrayList<>()).add(new Notice(message, stillTrue));
		}
	}

	private static void deliver(ServerPlayer player) {
		List<Notice> notices = WAITING.remove(player.getUUID());
		if (notices == null) return;
		// Several resumed jobs leave the same news: say it once.
		java.util.Set<String> said = new java.util.HashSet<>();
		for (Notice notice : notices) {
			if (notice.stillTrue().getAsBoolean() && said.add(notice.message().getString())) {
				player.sendSystemMessage(notice.message());
			}
		}
	}
}
