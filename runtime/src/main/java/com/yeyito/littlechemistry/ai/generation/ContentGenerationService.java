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
		return request(player.level().getServer(), Engine.NAMESPACE, type, requestedArmorSlot, requestedName, "",
				player.getUUID(), generationModel, player::sendSystemMessage, null);
	}

	/** Hears how a host's request ended (on the server thread). Not carried over a restart: use the runtime events. */
	public interface Outcome {
		void committed(DynamicContentDefinition definition);

		void failed(String message);
	}

	/**
	 * Starts generating fixed content for runtime host {@code host}: what to make is its {@code type}, its name and a
	 * free-text {@code brief}. {@code requester} (nullable) hears progress and the result in chat when online;
	 * {@code feedback} (nullable) hears the immediate answer (refusal or "is creating"). Returns whether a job started.
	 */
	public static boolean request(MinecraftServer server, String host, DynamicContentType type,
			DynamicArmorSlot requestedArmorSlot, String requestedName, String brief, UUID requester,
			GenerationModel generationModel, java.util.function.Consumer<Component> feedback, Outcome outcome) {
		return request(server, host, type, requestedArmorSlot, requestedName, brief, null, requester, generationModel,
				feedback, outcome);
	}

	/**
	 * As above, with a crafting-judge decision ({@link CraftRequestSection}) the job carries in its recipe context and
	 * verify enforces (e.g. "must invent a modifier"). {@code craftRequest} may be null.
	 */
	public static boolean request(MinecraftServer server, String host, DynamicContentType type,
			DynamicArmorSlot requestedArmorSlot, String requestedName, String brief,
			com.google.gson.JsonObject craftRequest, UUID requester, GenerationModel generationModel,
			java.util.function.Consumer<Component> feedback, Outcome outcome) {
		com.yeyito.littlechemistry.host.RuntimeHost owner =
				com.yeyito.littlechemistry.host.LcRuntime.hostOrFallback(host);
		java.util.function.Consumer<Component> answer = feedback == null ? message -> {
		} : feedback;
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) {
			answer.accept(error(owner, "Dynamic content is not available yet."));
			if (outcome != null) outcome.failed("Dynamic content is not available yet.");
			return false;
		}
		String displayName;
		String contentName;
		GenerationRequest request;
		try {
			if (type != DynamicContentType.ARMOR && requestedArmorSlot != null) {
				throw new IllegalArgumentException("Only armor content may specify an armor slot.");
			}
			if (!HostCapabilities.allowsType(owner, type)) {
				throw new IllegalArgumentException(owner.displayName() + " does not offer " + type.serializedName()
						+ " content.");
			}
			displayName = DynamicContentManager.normalizeDisplayName(requestedName);
			contentName = DynamicContentManager.normalizeIdentifier(displayName);
			if (manager.containsName(displayName)) {
				throw new IllegalArgumentException("Dynamic content named '" + contentName + "' already exists.");
			}
			request = GenerationRequest.fixed(type, requestedArmorSlot, displayName, 1, craftContext(craftRequest))
					.forHost(owner.namespace(), brief);
		} catch (IllegalArgumentException invalid) {
			answer.accept(error(owner, safeMessage(invalid)));
			if (outcome != null) outcome.failed(safeMessage(invalid));
			return false;
		}

		GenerationKey generationKey = new GenerationKey(server, contentName);
		ActiveJob job = new ActiveJob(server, request, generationModel, requester, outcome);
		if (ACTIVE.putIfAbsent(generationKey, job) != null) {
			answer.accept(error(owner, "Dynamic content named '" + contentName + "' is already being generated."));
			if (outcome != null) outcome.failed("'" + contentName + "' is already being generated.");
			return false;
		}
		String requestedKind = type == DynamicContentType.ARMOR && requestedArmorSlot != null
				? requestedArmorSlot.serializedName() + " armor" : type.serializedName();
		answer.accept(owner.prefix()
				.append(Component.literal(generationModel.displayName() + " is creating " + requestedKind + " '" + displayName + "'…")
						.withStyle(ChatFormatting.GRAY)));
		job.journal = journal(server, requester, request, generationModel);
		if (!start(server, generationKey, job)) {
			answer.accept(error(owner, "Could not start the generation job."));
			if (outcome != null) outcome.failed("Could not start the generation job.");
			return false;
		}
		return true;
	}

	private static com.google.gson.JsonObject craftContext(com.google.gson.JsonObject craftRequest) {
		if (craftRequest == null || craftRequest.isEmpty()) return null;
		com.google.gson.JsonObject context = new com.google.gson.JsonObject();
		context.add(CraftRequestSection.FIELD, craftRequest.deepCopy());
		return context;
	}

	/** Journals a wand or command creation so a restart carries it on; null when the journal cannot be written. */
	private static GenerationJob journal(MinecraftServer server, UUID requester, GenerationRequest generation,
			GenerationModel model) {
		com.google.gson.JsonObject request = new com.google.gson.JsonObject();
		request.addProperty("type", generation.fixedType().serializedName());
		if (generation.fixedArmorSlot() != null) request.addProperty("armorSlot", generation.fixedArmorSlot().serializedName());
		request.addProperty("displayName", generation.fixedDisplayName());
		request.addProperty("model", model.name());
		// Records without a host belong to Little Chemistry (every job journaled before hosts existed).
		if (!generation.host().equals(Engine.NAMESPACE)) request.addProperty("host", generation.host());
		if (!generation.brief().isEmpty()) request.addProperty("brief", generation.brief());
		if (generation.recipeContext() != null) request.add("recipeContext", generation.recipeContext());
		try {
			return GenerationJob.create(GenerationJob.directory(server), "content", request, null,
					requester == null ? java.util.List.of() : java.util.List.of(requester));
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
		String host = request.has("host") ? request.get("host").getAsString() : Engine.NAMESPACE;
		String brief = request.has("brief") ? request.get("brief").getAsString() : "";
		String contentName = DynamicContentManager.normalizeIdentifier(displayName);
		DynamicContentManager manager = DynamicContentManager.active();
		UUID requester = journal.requesters().stream().findFirst().orElse(null);
		if (manager != null && manager.containsName(displayName)) {
			Engine.LOGGER.info("{} already created {}; nothing to resume", journal, contentName);
			journal.finish();
			return;
		}
		com.yeyito.littlechemistry.host.RuntimeHost owner = com.yeyito.littlechemistry.host.LcRuntime.hostOrFallback(host);
		if (!host.equals(Engine.NAMESPACE) && !com.yeyito.littlechemistry.host.LcRuntime.registered(host)) {
			GenerationJobs.giveUp(server, journal, error(owner, "Could not carry on creating '" + displayName
					+ "': its mod (" + host + ") is no longer installed."));
			return;
		}
		GenerationKey generationKey = new GenerationKey(server, contentName);
		com.google.gson.JsonObject context = request.get("recipeContext") instanceof com.google.gson.JsonObject saved
				? saved : null;
		ActiveJob job = new ActiveJob(server, GenerationRequest.fixed(type, armorSlot, displayName, 1, context)
				.forHost(host, brief), model, requester, null);
		if (ACTIVE.putIfAbsent(generationKey, job) != null) {
			journal.finish();
			return;
		}
		job.journal = journal.adopt();
		if (!start(server, generationKey, job)) {
			GenerationJobs.giveUp(server, journal, error(owner, "Could not carry on creating '" + displayName
					+ "' after the server restarted."));
			return;
		}
		Engine.LOGGER.info("Resumed {} ({})", journal, displayName);
		GenerationJobs.tell(server, journal.requesters(), owner.message("The server restarted; "
				+ model.displayName() + " is still creating '" + displayName + "'.", ChatFormatting.GRAY),
				() -> ACTIVE.get(generationKey) == job);
	}

	private static boolean start(MinecraftServer server, GenerationKey generationKey, ActiveJob job) {
		UUID playerId = job.requester;
		com.yeyito.littlechemistry.host.RuntimeHost owner = job.request.runtimeHost();
		try {
			job.task = GENERATION_EXECUTOR.submit(() -> {
				try {
					if (!job.promise.isDone()) {
						ContentGenerationAgent agent = new ContentGenerationAgent(notice -> server.execute(() -> {
							ServerPlayer recipient = playerId == null ? null : server.getPlayerList().getPlayer(playerId);
							if (recipient != null) {
								recipient.sendSystemMessage(owner.message(notice, ChatFormatting.GRAY));
							}
						}));
						job.promise.complete(agent.generate(job.request, job.journal));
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
					completeOnServer(server, job, generated, failure, job.journal != null && job.journal.resumed());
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

	private static void completeOnServer(MinecraftServer server, ActiveJob job, GeneratedContentSpec generated,
			Throwable failure, boolean resumed) {
		UUID playerId = job.requester;
		GenerationRequest request = job.request;
		DynamicContentType type = request.fixedType();
		DynamicArmorSlot requestedArmorSlot = request.fixedArmorSlot();
		String displayName = request.fixedDisplayName();
		GenerationModel generationModel = job.model;
		com.yeyito.littlechemistry.host.RuntimeHost owner = request.runtimeHost();
		ServerPlayer online = playerId == null ? null : server.getPlayerList().getPlayer(playerId);
		// A job carried over a restart usually ends before its requester rejoins: they hear its outcome when they do.
		Recipient recipient = online != null ? online::sendSystemMessage
				: resumed && playerId != null
						? message -> GenerationJobs.tell(server, java.util.List.of(playerId), message, () -> true)
				: null;
		if (failure != null) {
			String message = safeMessage(failure);
			if (recipient != null) {
				recipient.send(error(owner, generationModel.displayName() + " could not create the content: " + message));
			}
			Engine.LOGGER.warn("Content generation for {} ({}) failed: {}", playerId, owner, message);
			if (job.outcome != null) job.outcome.failed(message);
			return;
		}
		DynamicContentManager activeManager = DynamicContentManager.active();
		if (activeManager == null || !activeManager.belongsTo(server)) {
			if (recipient != null) recipient.send(error(owner, "The server stopped before the content could be added."));
			if (job.outcome != null) job.outcome.failed("The server stopped before the content could be added.");
			return;
		}
		try {
			DynamicContentDefinition definition = activeManager.createGenerated(type, requestedArmorSlot, displayName,
					generated, owner.namespace());
			com.yeyito.littlechemistry.host.RuntimeEvents.CONTENT_COMMITTED.invoker().committed(server,
					owner.namespace(), definition, playerId == null ? java.util.Set.of() : java.util.Set.of(playerId));
			if (recipient != null) {
				String createdKind = type == DynamicContentType.ARMOR
						? definition.armor().slot().serializedName() + " armor" : type.serializedName();
				recipient.send(Component.literal("Created " + createdKind + " ")
						.withStyle(ChatFormatting.GREEN)
						.append(DynamicContentObjects.displayName(definition))
						.append(Component.literal(" as " + definition.hostId() + ".")
								.withStyle(ChatFormatting.GREEN)));
			}
			if (job.outcome != null) job.outcome.committed(definition);
		} catch (Exception error) {
			if (recipient != null) recipient.send(ContentGenerationService.error(owner, safeMessage(error)));
			Engine.LOGGER.error("Could not commit generated content for {}", owner, error);
			if (job.outcome != null) job.outcome.failed(safeMessage(error));
		} finally {
			if (generated != null) GenerationWorkspace.discardPending(generated);
		}
	}

	private interface Recipient {
		void send(Component message);
	}

	private static Component error(com.yeyito.littlechemistry.host.RuntimeHost host, String message) {
		return host.message(message, ChatFormatting.RED);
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
		private final GenerationRequest request;
		private final GenerationModel model;
		private final UUID requester;
		private final Outcome outcome;
		private final CompletableFuture<GeneratedContentSpec> promise = new CompletableFuture<>();
		private volatile Future<?> task;
		private volatile GenerationJob journal;

		private ActiveJob(MinecraftServer server, GenerationRequest request, GenerationModel model, UUID requester,
				Outcome outcome) {
			this.server = server;
			this.request = request;
			this.model = model;
			this.requester = requester;
			this.outcome = outcome;
		}
	}
}
