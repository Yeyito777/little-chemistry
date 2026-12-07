package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class ContentGenerationService {
	private static final ExecutorService GENERATION_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
	private static final Map<GenerationKey, ActiveJob> ACTIVE = new ConcurrentHashMap<>();

	private ContentGenerationService() {
	}

	public static boolean request(ServerPlayer player, DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName) {
		return request(player, type, requestedArmorSlot, requestedName, GenerationModel.OPUS);
	}

	public static boolean request(ServerPlayer player, DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName, GenerationModel generationModel) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			player.sendSystemMessage(error("Dynamic content is not available yet."));
			return false;
		}
		String displayName;
		String contentName;
		try {
			if (type != DynamicContentType.ARMOR && requestedArmorSlot != null) {
				throw new IllegalArgumentException("Only armor content may specify an armor slot.");
			}
			displayName = DynamicContentManager.normalizeDisplayName(requestedName);
			contentName = DynamicContentManager.normalizeIdentifier(displayName);
			if (manager.containsName(displayName)) {
				player.sendSystemMessage(error("Dynamic content named '" + contentName + "' already exists."));
				return false;
			}
		} catch (IllegalArgumentException invalid) {
			player.sendSystemMessage(error(safeMessage(invalid)));
			return false;
		}

		UUID playerId = player.getUUID();
		MinecraftServer server = player.level().getServer();
		GenerationKey generationKey = new GenerationKey(server, contentName);
		ActiveJob job = new ActiveJob(server);
		if (ACTIVE.putIfAbsent(generationKey, job) != null) {
			player.sendSystemMessage(error("Dynamic content named '" + contentName + "' is already being generated."));
			return false;
		}
		String requestedKind = type == DynamicContentType.ARMOR && requestedArmorSlot != null
				? requestedArmorSlot.serializedName() + " armor" : type.serializedName();
		player.sendSystemMessage(Component.literal("[Little Chemistry] ").withStyle(ChatFormatting.AQUA)
				.append(Component.literal(generationModel.displayName() + " is creating " + requestedKind + " '" + displayName + "'…")
						.withStyle(ChatFormatting.GRAY)));
		job.journal = journal(server, playerId, type, requestedArmorSlot, displayName, generationModel);
		if (!start(server, generationKey, job, playerId, type, requestedArmorSlot, displayName, generationModel)) {
			player.sendSystemMessage(error("Could not start the generation job."));
			return false;
		}
		return true;
	}

	/** Journals a wand or command creation so a restart carries it on; null when the journal cannot be written. */
	private static GenerationJob journal(MinecraftServer server, UUID playerId, DynamicContentType type,
			DynamicArmorSlot armorSlot, String displayName, GenerationModel model) {
		com.google.gson.JsonObject request = new com.google.gson.JsonObject();
		request.addProperty("type", type.serializedName());
		if (armorSlot != null) request.addProperty("armorSlot", armorSlot.serializedName());
		request.addProperty("displayName", displayName);
		request.addProperty("model", model.name());
		try {
			return GenerationJob.create(GenerationJob.directory(server), "content", request, null,
					java.util.List.of(playerId));
		} catch (java.io.IOException | RuntimeException error) {
			Engine.LOGGER.warn("Could not journal a content generation job; it will not survive a restart", error);
			return null;
		}
	}

	/** Carries on a wand or command creation an earlier server process journaled. */
	static void resume(MinecraftServer server, GenerationJob journal) {
		com.google.gson.JsonObject request = journal.request();
		DynamicContentType type = DynamicContentType.fromSerializedName(request.get("type").getAsString());
		DynamicArmorSlot armorSlot = request.has("armorSlot")
				? DynamicArmorSlot.parse(request.get("armorSlot").getAsString()) : null;
		String displayName = request.get("displayName").getAsString();
		GenerationModel model = GenerationModel.valueOf(request.get("model").getAsString());
		String contentName = DynamicContentManager.normalizeIdentifier(displayName);
		DynamicContentManager manager = DynamicContentManager.active();
		UUID playerId = journal.requesters().stream().findFirst().orElse(new UUID(0, 0));
		if (manager != null && manager.containsName(displayName)) {
			Engine.LOGGER.info("{} already created {}; nothing to resume", journal, contentName);
			journal.finish();
			return;
		}
		GenerationKey generationKey = new GenerationKey(server, contentName);
		ActiveJob job = new ActiveJob(server);
		if (ACTIVE.putIfAbsent(generationKey, job) != null) {
			journal.finish();
			return;
		}
		job.journal = journal.adopt();
		if (!start(server, generationKey, job, playerId, type, armorSlot, displayName, model)) {
			GenerationJobs.giveUp(server, journal, error("Could not carry on creating '" + displayName
					+ "' after the server restarted."));
			return;
		}
		Engine.LOGGER.info("Resumed {} ({})", journal, displayName);
		GenerationJobs.tell(server, journal.requesters(), Component.literal("[Little Chemistry] The server restarted; "
				+ model.displayName() + " is still creating '" + displayName + "'.").withStyle(ChatFormatting.GRAY),
				() -> ACTIVE.get(generationKey) == job);
	}

	private static boolean start(MinecraftServer server, GenerationKey generationKey, ActiveJob job, UUID playerId,
			DynamicContentType type, DynamicArmorSlot requestedArmorSlot, String displayName,
			GenerationModel generationModel) {
		try {
			job.task = GENERATION_EXECUTOR.submit(() -> {
				try {
					if (!job.promise.isDone()) {
						ContentGenerationAgent agent = new ContentGenerationAgent(notice -> server.execute(() -> {
							ServerPlayer recipient = server.getPlayerList().getPlayer(playerId);
							if (recipient != null) {
								recipient.sendSystemMessage(Component.literal("[Little Chemistry] " + notice)
										.withStyle(ChatFormatting.GRAY));
							}
						}));
						job.promise.complete(agent.generate(type, requestedArmorSlot, displayName, job.journal));
					}
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					job.promise.completeExceptionally(interrupted);
				} catch (Throwable error) {
					job.promise.completeExceptionally(error);
				}
			});
		} catch (Throwable submissionFailure) {
			ACTIVE.remove(generationKey, job);
			if (job.journal != null) job.journal.finish();
			Engine.LOGGER.error("Could not submit a Little Chemistry generation job", submissionFailure);
			return false;
		}

		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				if (generated != null) GenerationWorkspace.discardPending(generated);
				ACTIVE.remove(generationKey, job);
				return;
			}
			server.execute(() -> {
				try {
					completeOnServer(server, playerId, type, requestedArmorSlot, displayName,
							generationModel, generated, failure, job.journal != null && job.journal.resumed());
				} finally {
					if (job.journal != null) job.journal.finish();
					ACTIVE.remove(generationKey, job);
				}
			});
		});
		return true;
	}

	public static boolean request(ServerPlayer player, DynamicContentType type, String requestedName) {
		return request(player, type, null, requestedName);
	}

	public static void cancelForServer(MinecraftServer server) {
		for (Map.Entry<GenerationKey, ActiveJob> entry : ACTIVE.entrySet()) {
			ActiveJob job = entry.getValue();
			if (job.server == server && ACTIVE.remove(entry.getKey(), job)) {
				// A journaled job is suspended (its conversation keeps running) and resumes at the next start.
				if (job.journal != null) job.journal.suspend();
				if (job.journal != null && job.journal.suspended()) continue;
				job.promise.completeExceptionally(new IllegalStateException("Server stopped during content generation"));
				Future<?> task = job.task;
				if (task != null) task.cancel(true);
			}
		}
	}

	private static void completeOnServer(MinecraftServer server, UUID playerId, DynamicContentType type,
			DynamicArmorSlot requestedArmorSlot,
			String displayName, GenerationModel generationModel, GeneratedContentSpec generated, Throwable failure,
			boolean resumed) {
		ServerPlayer online = server.getPlayerList().getPlayer(playerId);
		// A job carried over a restart usually ends before its requester rejoins: they hear its outcome when they do.
		Recipient recipient = online != null ? online::sendSystemMessage
				: resumed ? message -> GenerationJobs.tell(server, java.util.List.of(playerId), message, () -> true)
				: null;
		if (failure != null) {
			String message = safeMessage(failure);
			if (recipient != null) {
				recipient.send(error(generationModel.displayName() + " could not create the content: " + message));
			}
			Engine.LOGGER.warn("Content generation for {} failed: {}", playerId, message);
			return;
		}
		DynamicContentManager activeManager = DynamicContentManager.active();
		if (activeManager == null || !activeManager.belongsTo(server)) {
			if (recipient != null) recipient.send(error("The server stopped before the content could be added."));
			return;
		}
		try {
			DynamicContentDefinition definition = requestedArmorSlot == null
					? activeManager.createGenerated(type, displayName, generated)
					: activeManager.createGenerated(type, requestedArmorSlot, displayName, generated);
			com.yeyito.littlechemistry.host.RuntimeEvents.CONTENT_COMMITTED.invoker().committed(server,
					com.yeyito.littlechemistry.runtime.Engine.NAMESPACE, definition, java.util.Set.of(playerId));
			if (recipient != null) {
				String createdKind = type == DynamicContentType.ARMOR
						? definition.armor().slot().serializedName() + " armor" : type.serializedName();
				recipient.send(Component.literal("Created " + createdKind + " ")
						.withStyle(ChatFormatting.GREEN)
						.append(DynamicContentObjects.displayName(definition))
						.append(Component.literal(" as little_chemistry:" + definition.name() + ".")
								.withStyle(ChatFormatting.GREEN)));
			}
		} catch (Exception error) {
			if (recipient != null) recipient.send(ContentGenerationService.error(safeMessage(error)));
			Engine.LOGGER.error("Could not commit generated Little Chemistry content", error);
		} finally {
			if (generated != null) GenerationWorkspace.discardPending(generated);
		}
	}

	private interface Recipient {
		void send(Component message);
	}

	private static Component error(String message) {
		return Component.literal("[Little Chemistry] " + message).withStyle(ChatFormatting.RED);
	}

	private static String safeMessage(Throwable throwable) {
		Throwable current = throwable;
		while (current.getCause() != null) current = current.getCause();
		String message = current.getMessage();
		if (message == null || message.isBlank()) return current.getClass().getSimpleName();
		String safe = message.replaceAll("[\\r\\n]+", " ").trim();
		return safe.length() <= 500 ? safe : safe.substring(0, 500) + "…";
	}

	private record GenerationKey(MinecraftServer server, String contentName) {
	}

	private static final class ActiveJob {
		private final MinecraftServer server;
		private final CompletableFuture<GeneratedContentSpec> promise = new CompletableFuture<>();
		private volatile Future<?> task;
		private volatile GenerationJob journal;

		private ActiveJob(MinecraftServer server) {
			this.server = server;
		}
	}
}
