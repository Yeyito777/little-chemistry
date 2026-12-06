package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ai.generation.RecipeGenerationAgent;
import com.yeyito.littlechemistry.ai.generation.RecipeVisualReferences;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

/** The server's invented recipes for vanilla workstations and the AI jobs inventing more. Server thread only. */
public final class StationRecipes {
	private static final int FORMAT = 1;
	/** Written instead of {@link #FORMAT} only while a recipe gives an existing registered item. */
	private static final int FORMAT_EXISTING_RESULTS = 2;

	private final AiCraftingManager manager;
	private final MinecraftServer server;
	private final Path file;
	private final Map<StationSignature, AiStationRecipe> recipes = new LinkedHashMap<>();
	private final Map<StationSignature, Job> jobs = new HashMap<>();

	private static final class Job {
		final StationSignature signature;
		final Set<UUID> requesters = new HashSet<>();
		final CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise = new CompletableFuture<>();
		Future<?> task;
		com.yeyito.littlechemistry.ai.generation.GenerationJob journal;
		int doneSweeps;

		Job(StationSignature signature) {
			this.signature = signature;
		}
	}

	StationRecipes(AiCraftingManager manager, MinecraftServer server, Path directory) throws IOException {
		this.manager = manager;
		this.server = server;
		this.file = directory.resolve("station-recipes.json");
		load();
	}

	public Collection<AiStationRecipe> all() {
		return Collections.unmodifiableCollection(recipes.values());
	}

	/** The invented result of these inputs, or empty. */
	public ItemStack find(VanillaStation station, List<ItemStack> inputs) {
		AiStationRecipe recipe = recipe(station, inputs);
		return recipe == null ? ItemStack.EMPTY : recipe.outputStack();
	}

	private AiStationRecipe recipe(VanillaStation station, List<ItemStack> inputs) {
		if (recipes.isEmpty()) return null;
		StationSignature signature = StationSignature.of(station, inputs);
		return signature == null ? null : recipes.get(signature);
	}

	/** The native recipe for stations vanilla drives through its RecipeManager. */
	@SuppressWarnings("unchecked")
	public <T extends Recipe<?>> Optional<RecipeHolder<T>> findHolder(VanillaStation station, List<ItemStack> inputs) {
		AiStationRecipe recipe = recipe(station, inputs);
		if (recipe == null || recipe.holder() == null || recipe.outputStack().isEmpty()) return Optional.empty();
		return Optional.of((RecipeHolder<T>)recipe.holder());
	}

	void index(Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> byKey) {
		for (AiStationRecipe recipe : recipes.values()) {
			if (recipe.holder() != null) byKey.put(recipe.holder().id(), recipe.holder());
		}
	}

	int activeJobs() {
		return jobs.size();
	}

	int state(StationMenuAccess menu) {
		StationSignature signature = StationSignature.of(menu.littleChemistry$station(), menu.littleChemistry$stationInputs());
		if (signature == null || menu.littleChemistry$vanillaHandles()) return AiRecipeMenuAccess.EMPTY_OR_VALID;
		if (recipes.containsKey(signature)) {
			return signature.station() == VanillaStation.ENCHANTING
					? StationMenuAccess.APPLY_RECIPE : AiRecipeMenuAccess.EMPTY_OR_VALID;
		}
		return jobs.containsKey(signature) ? AiRecipeMenuAccess.GENERATING : AiRecipeMenuAccess.MAKE_RECIPE_AVAILABLE;
	}

	/** Starts, or joins, the job inventing a recipe for the menu's current inputs. */
	boolean request(ServerPlayer player, StationMenuAccess menu) {
		if (player.containerMenu != menu || !player.containerMenu.stillValid(player)) {
			player.sendSystemMessage(AiCraftingManager.error("That workstation is no longer available."));
			return false;
		}
		VanillaStation station = menu.littleChemistry$station();
		StationSignature signature = StationSignature.of(station, menu.littleChemistry$stationInputs());
		if (signature == null) {
			player.sendSystemMessage(AiCraftingManager.error("Put something in the " + station.displayName() + " first."));
			return false;
		}
		if (menu.littleChemistry$vanillaHandles() || recipes.containsKey(signature)) {
			player.sendSystemMessage(AiCraftingManager.error("Those ingredients already have a recipe here."));
			return false;
		}
		Job existing = jobs.get(signature);
		if (existing != null) {
			existing.requesters.add(player.getUUID());
			if (existing.journal != null) existing.journal.addRequester(player.getUUID());
			return true;
		}
		if (!manager.canStartJob()) {
			player.sendSystemMessage(AiCraftingManager.error("The AI is busy inventing other recipes. Try again shortly."));
			return false;
		}
		Job job = new Job(signature);
		job.requesters.add(player.getUUID());
		jobs.put(signature, job);
		try {
			JsonObject context = signature.toAiContext();
			job.journal = manager.journal("station", context, null, null, lock(signature), job.requesters);
			job.task = manager.submitGeneration(job.promise, context, null, null, job.requesters, job.journal);
		} catch (Throwable submissionFailure) {
			AiCraftingManager.finishJournal(job.journal);
			jobs.remove(signature);
			player.sendSystemMessage(AiCraftingManager.error("Could not start the recipe generation job."));
			LittleChemistry.LOGGER.error("Could not submit a workstation recipe generation job", submissionFailure);
			return false;
		}
		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				AiCraftingManager.discardPendingSource(generated);
				return;
			}
			server.execute(() -> complete(job, generated, failure));
		});
		return true;
	}

	private void complete(Job job, RecipeGenerationAgent.GeneratedRecipe generated, Throwable failure) {
		if (jobs.get(job.signature) != job) {
			AiCraftingManager.discardPendingSource(generated);
			return;
		}
		String station = job.signature.station().displayName();
		DynamicContentManager contentManager = null;
		DynamicContentDefinition created = null;
		Path transaction = null;
		try {
			if (failure != null) {
				String message = AiCraftingManager.safeMessage(failure);
				manager.notifyRequesters(job.requesters, AiCraftingManager.error("The AI could not make this recipe: " + message));
				LittleChemistry.LOGGER.warn("AI {} recipe generation failed: {}", station, message);
				return;
			}
			if (job.signature.referencesUnavailableDynamicContent()) {
				manager.notifyRequesters(job.requesters, AiCraftingManager.error(
						"An ingredient was deleted while its recipe was being made."));
				return;
			}
			if (generated.isExisting()) {
				List<ItemStack> inputs = job.signature.inputs();
				List<Integer> consumed = new ArrayList<>(java.util.Collections.nCopies(inputs.size(), 1));
				AiCraftingManager.requireExistingResult(generated, inputs, consumed);
				int count = Math.min(generated.outputCount(), job.signature.station().maximumOutput());
				Map<StationSignature, AiStationRecipe> updated = new LinkedHashMap<>(recipes);
				updated.put(job.signature, new AiStationRecipe(job.signature, generated.existingOutput(), count,
						job.signature.visualReferenceDigest(), UUID.randomUUID()));
				install(updated);
				manager.notifyRequesters(job.requesters,
						AiCraftingManager.existingResultMessage(station + " recipe found", generated));
				return;
			}
			contentManager = DynamicContentManager.active();
			if (contentManager == null || !contentManager.belongsTo(server)) return;
			String displayName = AiCraftingManager.uniqueDisplayName(contentManager, generated.displayName());
			transaction = manager.beginRecipeTransaction(displayName);
			created = generated.armorSlot() == null
					? contentManager.createGenerated(generated.type(), displayName, generated.content())
					: contentManager.createGenerated(generated.type(), generated.armorSlot(), displayName, generated.content());
			int count = Math.min(generated.outputCount(), job.signature.station().maximumOutput());
			Map<StationSignature, AiStationRecipe> updated = new LinkedHashMap<>(recipes);
			updated.put(job.signature, new AiStationRecipe(job.signature, created.name(), count,
					job.signature.visualReferenceDigest(), UUID.randomUUID()));
			install(updated);
			com.yeyito.littlechemistry.space.InventionCredits.record(server, created, job.requesters);
			manager.finishRecipeTransactionQuietly(transaction);
			transaction = null;
			String quantity = count == 1 ? "" : count + " × ";
			manager.notifyRequesters(job.requesters, Component.literal("[Little Chemistry] " + station + " recipe invented: "
					+ quantity).withStyle(ChatFormatting.GREEN)
					.append(DynamicContentObjects.displayName(created))
					.append(Component.literal(".").withStyle(ChatFormatting.GREEN)));
		} catch (Exception error) {
			boolean rolledBack = created == null;
			if (created != null && contentManager != null) {
				try {
					contentManager.delete(List.of(created.name()));
					rolledBack = true;
				} catch (Exception rollbackFailure) {
					error.addSuppressed(rollbackFailure);
				}
			}
			if (rolledBack) manager.finishRecipeTransactionQuietly(transaction);
			manager.notifyRequesters(job.requesters, AiCraftingManager.error(
					"Could not save the invented recipe: " + AiCraftingManager.safeMessage(error)));
			LittleChemistry.LOGGER.error("Could not commit an AI {} recipe", station, error);
		} finally {
			AiCraftingManager.discardPendingSource(generated);
			AiCraftingManager.finishJournal(job.journal);
			jobs.remove(job.signature, job);
			refreshOpenMenus();
		}
	}

	boolean hasOutput(String contentName) {
		return recipes.values().stream().anyMatch(recipe -> recipe.outputName().equals(contentName));
	}

	/** Drops recipes and jobs that use or produce deleted content. */
	void removeReferences(Set<String> names) throws IOException {
		for (Job job : List.copyOf(jobs.values())) {
			if (!job.signature.referencesDynamicContent(names) || !jobs.remove(job.signature, job)) continue;
			AiCraftingManager.finishJournal(job.journal);
			if (job.task != null) job.task.cancel(true);
			manager.notifyRequesters(job.requesters, AiCraftingManager.error(
					"Recipe generation stopped because one of its ingredients was deleted."));
		}
		Map<StationSignature, AiStationRecipe> updated = new LinkedHashMap<>(recipes);
		updated.entrySet().removeIf(entry -> names.contains(entry.getValue().outputName())
				|| entry.getKey().referencesDynamicContent(names));
		if (updated.size() == recipes.size()) return;
		install(updated);
		refreshOpenMenus();
	}

	void stop() {
		for (Job job : List.copyOf(jobs.values())) {
			// A journaled job is suspended for the next start instead of cancelled.
			if (job.journal != null) job.journal.suspend();
			if (job.journal != null && job.journal.suspended()) continue;
			job.promise.completeExceptionally(new IllegalStateException("Server stopped during recipe generation"));
			if (job.task != null) job.task.cancel(true);
		}
		jobs.clear();
	}

	private JsonObject lock(StationSignature signature) {
		JsonObject lock = new JsonObject();
		lock.add("signature", RecipeJobCodec.station(manager.jsonOps(), signature));
		return lock;
	}

	/** Carries on a vanilla-station recipe job an earlier server process journaled. */
	void resume(com.yeyito.littlechemistry.ai.generation.GenerationJob journal) {
		StationSignature signature = RecipeJobCodec.station(manager.jsonOps(),
				journal.lock().getAsJsonObject("signature"));
		if (signature.referencesUnavailableDynamicContent()) {
			com.yeyito.littlechemistry.ai.generation.GenerationJobs.giveUp(server, journal, AiCraftingManager.error(
					"An ingredient was deleted, so the recipe the AI was inventing before the restart was dropped."));
			return;
		}
		if (recipes.containsKey(signature) || jobs.containsKey(signature)) {
			journal.finish();
			return;
		}
		Job job = new Job(signature);
		job.journal = journal.adopt();
		job.requesters.addAll(journal.requesters());
		jobs.put(signature, job);
		job.task = manager.submitGeneration(job.promise, journal.request().getAsJsonObject("context"), null, null,
				job.requesters, job.journal);
		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				AiCraftingManager.discardPendingSource(generated);
				return;
			}
			server.execute(() -> complete(job, generated, failure));
		});
		manager.announceResumed(journal, job.requesters, () -> jobs.get(signature) == job);
	}

	/** Completes a job whose result arrived but whose completion never ran, so its menus leave "Making Recipe". */
	void sweep() {
		for (Job job : List.copyOf(jobs.values())) {
			if (RecipeJobSweep.stale(job.promise, job.journal, () -> ++job.doneSweeps, () -> job.doneSweeps = 0)) {
				LittleChemistry.LOGGER.warn("Completing a station recipe job whose completion never ran");
				complete(job, RecipeJobSweep.resultOf(job.promise), RecipeJobSweep.failureOf(job.promise));
			}
		}
	}

	private void refreshOpenMenus() {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.containerMenu instanceof StationMenuAccess menu) menu.littleChemistry$refreshStation();
		}
	}

	private void install(Map<StationSignature, AiStationRecipe> updated) throws IOException {
		save(updated.values());
		recipes.clear();
		recipes.putAll(updated);
		manager.rebuildRecipeIndex();
		com.yeyito.littlechemistry.viewer.RecipeViewerServer.markDirty();
	}

	private void load() throws IOException {
		if (!Files.isRegularFile(file)) return;
		JsonObject root = AiCraftingManager.parseObject(file);
		AiCraftingManager.requireFormat(root, 1, FORMAT_EXISTING_RESULTS);
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		boolean pruned = false;
		for (JsonElement element : root.getAsJsonArray("recipes")) {
			JsonObject encoded = element.getAsJsonObject();
			try {
				VanillaStation station = VanillaStation.parse(encoded.get("station").getAsString());
				List<ItemStack> inputs = new ArrayList<>();
				for (JsonElement input : encoded.getAsJsonArray("inputs")) {
					inputs.add(ItemStack.OPTIONAL_CODEC.parse(ops, input).getOrThrow(IOException::new));
				}
				StationSignature signature = new StationSignature(station, inputs);
				String output = encoded.get("output").getAsString();
				String digest = RecipeVisualReferences.migrateCompatibleDigestForStacks(signature.inputs(),
						encoded.get("visualReferenceDigest").getAsString());
				if (!RecipeOutputs.isValidStoredOutput(output)) throw new IllegalArgumentException("Invalid output");
				if (!RecipeOutputs.available(output) || signature.referencesUnavailableDynamicContent()
						|| !digest.equals(signature.visualReferenceDigest())) {
					pruned = true;
					continue;
				}
				if (recipes.putIfAbsent(signature, new AiStationRecipe(signature, output,
						encoded.get("outputCount").getAsInt(), digest,
						UUID.fromString(encoded.get("id").getAsString()))) != null) {
					pruned = true;
				}
			} catch (IllegalArgumentException | NullPointerException | IllegalStateException invalid) {
				throw new IOException("Invalid AI workstation recipe in " + file.getFileName(), invalid);
			}
		}
		if (pruned) save(recipes.values());
	}

	private void save(Collection<AiStationRecipe> saved) throws IOException {
		JsonObject root = new JsonObject();
		root.addProperty("format", saved.stream().anyMatch(recipe -> RecipeOutputs.isRegistryOutput(recipe.outputName()))
				? FORMAT_EXISTING_RESULTS : FORMAT);
		JsonArray encodedRecipes = new JsonArray();
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		for (AiStationRecipe recipe : saved) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("station", recipe.signature().station().id());
			encoded.addProperty("id", recipe.id().toString());
			JsonArray inputs = new JsonArray();
			for (ItemStack input : recipe.signature().inputs()) {
				inputs.add(ItemStack.OPTIONAL_CODEC.encodeStart(ops, input).getOrThrow(IOException::new));
			}
			encoded.add("inputs", inputs);
			encoded.addProperty("output", recipe.outputName());
			encoded.addProperty("outputCount", recipe.outputCount());
			encoded.addProperty("visualReferenceDigest", recipe.visualReferenceDigest());
			encodedRecipes.add(encoded);
		}
		root.add("recipes", encodedRecipes);
		AiCraftingManager.writeAtomically(file, root);
	}
}
