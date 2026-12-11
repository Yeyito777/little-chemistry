package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.LittleChemistrySettings;
import com.yeyito.littlechemistry.ai.generation.GenerationJob;
import com.yeyito.littlechemistry.ai.generation.GenerationJobs;
import com.yeyito.littlechemistry.ai.generation.GenerationWorkspace;
import com.yeyito.littlechemistry.ai.generation.RecipeGenerationAgent;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlaceGhostRecipePacket;
import net.minecraft.network.protocol.game.ClientboundRecipeBookAddPacket;
import net.minecraft.network.protocol.game.ClientboundRecipeBookRemovePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.recipebook.PlaceRecipeHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Owns physical and portable crafting grids, persistent AI recipes, and active recipe jobs. */
public final class AiCraftingManager implements WorkstationRecipeService {
	private static final int TABLES_FORMAT = 2;
	private static final int RECIPES_FORMAT = 7;
	/** Written instead of {@link #RECIPES_FORMAT} only while a recipe gives an existing registered item. */
	private static final int RECIPES_FORMAT_EXISTING_RESULTS = 8;
	// This is the canonical server-wide limit for concurrent crafts of every supported kind.
	private static final int MAX_ACTIVE_JOBS = 32;
	private static final int PARTICLE_INTERVAL_TICKS = 8;
	private static final ExecutorService GENERATION_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
	private static final LittleChemistrySettings SETTINGS = new LittleChemistrySettings();
	private static volatile AiCraftingManager active;

	private final MinecraftServer server;
	private final Path tablesFile;
	private final Path recipesFile;
	private final Path recipeTransactionsDirectory;
	private final StationRecipes stations;
	private final Map<TableKey, SharedCraftingContainer> tables = new HashMap<>();
	private final Map<UUID, SharedCraftingContainer> portableTables = new HashMap<>();
	private final Map<RecipeSignature, AiCraftingRecipe> recipes = new LinkedHashMap<>();
	private final Map<SmeltingRecipeSignature, AiSmeltingRecipe> smeltingRecipes = new LinkedHashMap<>();
	private final Map<WorkstationRecipeSignature, AiWorkstationRecipe> workstationRecipes = new LinkedHashMap<>();
	private final Map<ResourceKey<Recipe<?>>, RecipeHolder<?>> recipesByKey = new HashMap<>();
	private final Map<RecipeSignature, RecipeDisplayId> recipeDisplayIds = new LinkedHashMap<>();
	private final Map<RecipeDisplayId, AiCraftingRecipe> recipesByDisplayId = new HashMap<>();
	private final Map<RecipeSignature, ActiveJob> jobs = new HashMap<>();
	private final Map<SmeltingRecipeSignature, ActiveSmeltingJob> smeltingJobs = new HashMap<>();
	/** Position-keyed lock registry; equal signatures at different positions may share one job value. */
	private final Map<WorkstationKey, ActiveWorkstationJob> workstationJobs = new HashMap<>();
	private final Map<Container, SmeltingRecipeSignature> furnaceLocks = new IdentityHashMap<>();
	private final Set<SharedCraftingContainer> animatedTables =
			Collections.newSetFromMap(new IdentityHashMap<>());
	/** Portable tables whose journaled job resumed before their carrier was seen again; locked when it is. */
	private final Map<UUID, ActiveJob> resumedPortableJobs = new HashMap<>();
	/** Furnaces whose journaled smelting job resumed; locked when their block entity is next asked about. */
	private final Map<TableKey, ActiveSmeltingJob> resumedFurnaceJobs = new HashMap<>();
	private int sweepTicks;
	private int tableFlushWait;
	/** Recipes each workstation family member shares, by ancestor name and family key; rebuilt on change. */
	private final Map<String, Map<WorkstationFamilies.Key, AiWorkstationRecipe>> familyIndex = new HashMap<>();
	/** A child workstation's inherited recipe per captured signature (empty: none); cleared on change. */
	private final Map<WorkstationRecipeSignature, Optional<AiWorkstationRecipe>> inheritedRecipes = new HashMap<>();
	private List<DynamicContentDefinition> familyCatalog;
	private int workstationRecipeRevision;
	private int nextRecipeDisplayId = -1;
	private int particleTicks;
	private boolean tablesDirty;
	private boolean recipesNeedRewrite;

	private AiCraftingManager(MinecraftServer server) throws IOException {
		this.server = server;
		Path directory = server.getWorldPath(LevelResource.ROOT).resolve("little-chemistry");
		this.tablesFile = directory.resolve("crafting-tables.json");
		this.recipesFile = directory.resolve("ai-recipes.json");
		this.recipeTransactionsDirectory = directory.resolve("recipe-transactions");
		loadTables();
		loadRecipes();
		this.stations = new StationRecipes(this, server, directory);
		if (pruneUnavailableRecipes()) recipesNeedRewrite = true;
		if (recipesNeedRewrite) saveRecipes(recipes, smeltingRecipes);
		recoverRecipeTransactions();
		rebuildRecipeIndex();
		for (Map.Entry<RecipeSignature, AiCraftingRecipe> entry : recipes.entrySet()) {
			assignRecipeDisplay(entry.getKey(), entry.getValue());
		}
		clearInvalidReadyTables();
	}

	public static void start(MinecraftServer server) {
		try {
			AiCraftingManager manager = new AiCraftingManager(server);
			active = manager;
			LittleChemistry.LOGGER.info("Loaded {} shared crafting tables, {} AI crafting recipes, {} AI smelting recipes, and {} AI workstation recipes",
					manager.tables.size(), manager.recipes.size(), manager.smeltingRecipes.size(),
					manager.workstationRecipes.size());
		} catch (IOException error) {
			throw new IllegalStateException("Could not load Little Chemistry crafting data", error);
		}
	}

	public static void stop(MinecraftServer server) {
		AiCraftingManager manager = active;
		if (manager == null || manager.server != server) return;
		active = null;
		// Journaled jobs are suspended, not cancelled: their conversations keep running and the next start resumes them.
		for (ActiveJob job : List.copyOf(manager.jobs.values())) {
			if (suspendOrCancel(job.journal, job.promise, job.task)) continue;
			job.tables.forEach(table -> table.unlock(job.signature));
		}
		manager.jobs.clear();
		manager.portableTables.clear();
		manager.resumedPortableJobs.clear();
		manager.resumedFurnaceJobs.clear();
		for (ActiveSmeltingJob job : List.copyOf(manager.smeltingJobs.values())) {
			suspendOrCancel(job.journal, job.promise, job.task);
		}
		manager.smeltingJobs.clear();
		Set<ActiveWorkstationJob> workstationJobs = new HashSet<>(manager.workstationJobs.values());
		workstationJobs.removeIf(job -> suspendOrCancel(job.journal, job.promise, job.task));
		manager.workstationJobs.clear();
		for (ActiveWorkstationJob job : workstationJobs) {
			job.workstations.forEach(key -> manager.finishLoadedWorkstation(key, job.signature, false));
		}
		manager.furnaceLocks.clear();
		manager.stations.stop();
		StationTableWork.clear();
		try {
			manager.flushTables();
		} catch (IOException error) {
			LittleChemistry.LOGGER.error("Could not save shared crafting tables while stopping", error);
		}
	}

	/** Invented recipes of the other vanilla workstations. */
	public StationRecipes stations() {
		return stations;
	}

	boolean canStartJob() {
		return activeJobCount() < MAX_ACTIVE_JOBS;
	}

	/** Every AI recipe's output and inputs, for crafting depth (server thread or a depth query). */
	public void reportRecipes(com.yeyito.littlechemistry.station.CraftingDepth.RecipeSink sink) {
		for (AiCraftingRecipe recipe : List.copyOf(recipes.values())) {
			sink.recipe(recipe.outputName(), recipe.signature().ingredients());
		}
		for (AiSmeltingRecipe recipe : List.copyOf(smeltingRecipes.values())) {
			sink.recipe(recipe.assemble(null), List.of(recipe.signature().ingredient()));
		}
		for (AiWorkstationRecipe recipe : List.copyOf(workstationRecipes.values())) {
			if (recipe.isRejected()) continue;
			sink.recipe(recipe.outputName(), recipe.signature().ingredients().stream()
					.map(WorkstationRecipeSignature.Ingredient::stack).toList());
		}
		for (AiStationRecipe recipe : List.copyOf(stations.all())) {
			sink.recipe(recipe.outputStack(), recipe.signature().inputs());
		}
	}

	/** The layout of an AI crafting recipe whose output matches, or null (admin and test tooling). */
	public @org.jspecify.annotations.Nullable RecipeSignature craftingRecipeMaking(
			java.util.function.Predicate<ItemStack> output) {
		for (AiCraftingRecipe recipe : List.copyOf(recipes.values())) {
			if (output.test(recipe.outputStack())) return recipe.signature();
		}
		return null;
	}

	MinecraftServer server() {
		return server;
	}

	public static AiCraftingManager active() {
		return active;
	}

	public boolean belongsTo(Level level) {
		return level.getServer() == server;
	}

	public boolean ownsRecipeManager(RecipeManager recipeManager) {
		return server.getRecipeManager() == recipeManager;
	}

	public static void tick(MinecraftServer server) {
		AiCraftingManager manager = active;
		if (manager == null || manager.server != server) return;
		if (++manager.particleTicks >= PARTICLE_INTERVAL_TICKS) {
			manager.particleTicks = 0;
			manager.emitTableParticles();
		}
		if (++manager.sweepTicks >= LOCK_SWEEP_INTERVAL_TICKS) {
			manager.sweepTicks = 0;
			manager.sweepOrphanLocks();
		}
		if (!manager.tablesDirty) return;
		// Grids change every tick under automation (hoppers, assemblers): write the tables file at most every
		// couple of seconds (and always on stop), not once per change.
		if (++manager.tableFlushWait < TABLE_FLUSH_INTERVAL_TICKS) return;
		manager.tableFlushWait = 0;
		try {
			manager.flushTables();
		} catch (IOException error) {
			LittleChemistry.LOGGER.error("Could not save shared crafting table contents", error);
		}
	}

	public SharedCraftingContainer table(ServerLevel level, BlockPos pos) {
		TableKey key = TableKey.of(level, pos);
		return tables.computeIfAbsent(key, ignored -> SharedCraftingContainer.physical(this, key, List.of()));
	}

	public SharedCraftingContainer portableTable(ServerLevel level, UUID tableId, ItemStack carrier) {
		SharedCraftingContainer table = portableTables.get(tableId);
		if (table == null) {
			NonNullList<ItemStack> items = portableItems(carrier);
			PortableCraftingState savedState = carrier.get(PortableCraftingComponents.STATE);
			boolean recipeReady = savedState != null && hasCraftingResult(items, level);
			table = SharedCraftingContainer.portable(this, tableId, items, recipeReady);
			portableTables.put(tableId, table);
		}
		table.attachPortableCarrier(carrier);
		relockResumedPortable(tableId, table);
		return table;
	}

	/** Reattaches moved/reloaded carrier stacks and repairs stale state left by an interrupted server. */
	public void reconcilePortableStack(ItemStack carrier, ServerLevel level) {
		UUID tableId = carrier.get(PortableCraftingComponents.TABLE_ID);
		if (tableId == null) return;

		SharedCraftingContainer table = portableTables.get(tableId);
		if (table != null) {
			table.attachPortableCarrier(carrier);
			if (!table.hasViewers() && !table.isLocked()) portableTables.remove(tableId, table);
			return;
		}
		if (resumedPortableJobs.containsKey(tableId)) {
			portableTable(level, tableId, carrier);
			return;
		}

		PortableCraftingState savedState = carrier.get(PortableCraftingComponents.STATE);
		if (savedState == null) return;
		boolean recipeReady = hasCraftingResult(portableItems(carrier), level);
		if (recipeReady) {
			if (savedState != PortableCraftingState.READY) {
				carrier.set(PortableCraftingComponents.STATE, PortableCraftingState.READY);
			}
		} else {
			carrier.remove(PortableCraftingComponents.STATE);
		}
	}

	public boolean isLocked(ServerLevel level, BlockPos pos) {
		SharedCraftingContainer table = tables.get(TableKey.of(level, pos));
		return table != null && table.isLocked();
	}

	public Optional<RecipeHolder<CraftingRecipe>> findRecipe(CraftingInput input, Level level) {
		if (level.getServer() != server) return Optional.empty();
		RecipeSignature signature = RecipeSignature.fromInput(input);
		if (signature == null) return Optional.empty();
		AiCraftingRecipe recipe = recipes.get(signature);
		if (recipe == null) recipe = recipes.get(signature.mirrored());
		if (recipe == null || !recipe.outputAvailable()) return Optional.empty();
		if (CraftJudgeFlow.inHands() && !recipe.allowedByHand()) return Optional.empty();
		return Optional.of(craftingHolder(recipe));
	}

	public Optional<RecipeHolder<SmeltingRecipe>> findSmeltingRecipe(SingleRecipeInput input, Level level) {
		if (level.getServer() != server) return Optional.empty();
		SmeltingRecipeSignature signature = SmeltingRecipeSignature.fromInput(input);
		if (signature == null) return Optional.empty();
		AiSmeltingRecipe recipe = smeltingRecipes.get(signature);
		if (recipe == null || !recipe.outputAvailable()) return Optional.empty();
		return Optional.of(smeltingHolder(recipe));
	}

	public boolean hasSmeltingRecipe(ItemStack stack, Level level) {
		return findSmeltingRecipe(new SingleRecipeInput(stack), level).isPresent();
	}

	public boolean hasAnySmeltingRecipe(ItemStack stack, Level level) {
		return belongsTo(level) && server.getRecipeManager()
				.getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(stack), level).isPresent();
	}

	/**
	 * The recipe for a placed workstation's captured inputs. The workstation's own working recipe wins; inputs it makes
	 * nothing from use what its family ancestors make (see {@link WorkstationFamilies#runs}).
	 */
	public AiWorkstationRecipe findWorkstationRecipe(WorkstationRecipeSignature signature) {
		if (signature == null) return null;
		AiWorkstationRecipe own = workstationRecipes.get(signature);
		if (own == null) own = alternateWorkstationRecipe(signature);
		boolean ownWorks = own != null && !own.isRejected() && own.outputAvailable();
		AiWorkstationRecipe recipe = WorkstationFamilies.runs(own, ownWorks, () -> inheritedWorkstationRecipe(signature));
		return recipe != null && recipe.outputAvailable() ? recipe : null;
	}

	/** An alternate input set declared for this station's process that matches these inputs by slot, item and count. */
	private AiWorkstationRecipe alternateWorkstationRecipe(WorkstationRecipeSignature signature) {
		WorkstationFamilies.Key key = WorkstationFamilies.key(signature.ingredients(), null);
		if (key == null) return null;
		AiWorkstationRecipe alternate = familyRecipes(signature.workstationName()).get(key);
		if (alternate == null || !alternate.isAlternate()
				|| !alternate.signature().processId().equals(signature.processId())) {
			return null;
		}
		return new AiWorkstationRecipe(signature, alternate.outputName(), alternate.outputCount(),
				alternate.recipeData(), true);
	}

	/** Changes whenever any workstation recipe, family link, or definition changes; placed workstations re-check then. */
	public int workstationRecipeStamp() {
		noteCatalog();
		return workstationRecipeRevision;
	}

	/** Called after a workstation's recipesFrom changes outside a generation (the family command). */
	public void workstationFamiliesChanged() {
		workstationRecipesChanged();
		com.yeyito.littlechemistry.viewer.RecipeViewerServer.markDirty();
	}

	private void workstationRecipesChanged() {
		com.yeyito.littlechemistry.station.CraftingDepth.invalidate();
		workstationRecipeRevision++;
		familyIndex.clear();
		inheritedRecipes.clear();
	}

	private void noteCatalog() {
		List<DynamicContentDefinition> current = DynamicContentCatalog.definitions();
		if (current != familyCatalog) {
			familyCatalog = current;
			workstationRecipesChanged();
		}
	}

	private AiWorkstationRecipe inheritedWorkstationRecipe(WorkstationRecipeSignature signature) {
		noteCatalog();
		Optional<AiWorkstationRecipe> cached = inheritedRecipes.get(signature);
		if (cached != null) return cached.orElse(null);
		AiWorkstationRecipe found = null;
		DynamicContentDefinition child = DynamicContentCatalog.find(signature.workstationName());
		if (child != null && child.workstation() != null && !child.workstation().recipesFrom().isEmpty()) {
			int capacity = child.workstation().primaryOutputSlot().maxStack();
			for (WorkstationFamilies.Link link : WorkstationFamilies.ancestors(child, DynamicContentCatalog::find)) {
				WorkstationFamilies.Key key = WorkstationFamilies.key(signature.ingredients(), link.childToAncestor());
				if (key == null) continue;
				AiWorkstationRecipe recipe = familyRecipes(link.ancestor().name()).get(key);
				if (recipe == null || recipe.isRejected() || !recipe.outputAvailable()
						|| recipe.outputCount() > capacity) continue;
				found = new AiWorkstationRecipe(signature, recipe.outputName(), recipe.outputCount(),
						WorkstationFamilies.adaptRecipeData(child.workstation().recipeDataSchema(), recipe.recipeData()));
				break;
			}
		}
		if (inheritedRecipes.size() > 4_096) inheritedRecipes.clear();
		inheritedRecipes.put(signature, Optional.ofNullable(found));
		return found;
	}

	private static final int MAX_FAMILY_CONTEXT_RECIPES = 24;

	/**
	 * The cached recipes of this workstation's family (the stations it shares recipes from, and those sharing its), with
	 * their slots named as this workstation's, most relevant first (sharing an ingredient with {@code signature}).
	 */
	JsonArray familyContext(DynamicContentDefinition definition, WorkstationRecipeSignature signature) {
		record Candidate(JsonObject entry, boolean related) {
		}
		Set<String> identities = new HashSet<>();
		for (WorkstationRecipeSignature.Ingredient ingredient : signature.ingredients()) {
			identities.add(RecipeOutputs.identity(ingredient.stack()));
		}
		List<Candidate> candidates = new ArrayList<>();
		for (WorkstationFamilies.Link link : WorkstationFamilies.ancestors(definition, DynamicContentCatalog::find)) {
			Map<String, String> toHere = WorkstationFamilies.invert(link.childToAncestor());
			for (AiWorkstationRecipe recipe : familyRecipes(link.ancestor().name()).values()) {
				JsonObject entry = familyEntry(link.ancestor(), "parent", recipe, toHere, identities);
				if (entry != null) candidates.add(new Candidate(entry, entry.remove("related").getAsBoolean()));
			}
		}
		for (DynamicContentDefinition descendant : WorkstationFamilies.descendants(definition.name(),
				DynamicContentCatalog.definitions(), DynamicContentCatalog::find)) {
			Map<String, String> toHere = null;
			for (WorkstationFamilies.Link link : WorkstationFamilies.ancestors(descendant, DynamicContentCatalog::find)) {
				if (link.ancestor().name().equals(definition.name())) toHere = link.childToAncestor();
			}
			if (toHere == null) continue;
			for (AiWorkstationRecipe recipe : familyRecipes(descendant.name()).values()) {
				JsonObject entry = familyEntry(descendant, "shares this station's recipes", recipe, toHere, identities);
				if (entry != null) candidates.add(new Candidate(entry, entry.remove("related").getAsBoolean()));
			}
		}
		JsonArray result = new JsonArray();
		candidates.stream().filter(Candidate::related).limit(MAX_FAMILY_CONTEXT_RECIPES)
				.forEach(candidate -> result.add(candidate.entry()));
		candidates.stream().filter(candidate -> !candidate.related())
				.limit(Math.max(0, MAX_FAMILY_CONTEXT_RECIPES - result.size()))
				.forEach(candidate -> result.add(candidate.entry()));
		return result;
	}

	private static JsonObject familyEntry(DynamicContentDefinition station, String relation, AiWorkstationRecipe recipe,
			Map<String, String> slotsHere, Set<String> identities) {
		if (recipe.isRejected() || !recipe.outputAvailable()) return null;
		JsonObject entry = new JsonObject();
		entry.addProperty("workstation", LittleChemistry.MOD_ID + ":" + station.name());
		entry.addProperty("workstationName", station.displayName());
		entry.addProperty("relation", relation);
		JsonArray inputs = new JsonArray();
		boolean related = false;
		for (WorkstationRecipeSignature.Ingredient ingredient : recipe.signature().ingredients()) {
			JsonObject input = new JsonObject();
			String slot = slotsHere.get(ingredient.slotId());
			input.addProperty("slot", slot == null ? ingredient.slotId() : slot);
			input.addProperty("itemId", RecipeOutputs.identity(ingredient.stack()));
			input.addProperty("displayName", ItemIdentity.realName(ingredient.stack()));
			input.addProperty("count", ingredient.count());
			input.addProperty("use", ingredient.use().name().toLowerCase(java.util.Locale.ROOT));
			related |= identities.contains(RecipeOutputs.identity(ingredient.stack()));
			inputs.add(input);
		}
		entry.add("inputs", inputs);
		JsonObject result = new JsonObject();
		ItemStack output = recipe.outputStack();
		result.addProperty("id", RecipeOutputs.identity(recipe.outputName()));
		result.addProperty("displayName", output.getHoverName().getString());
		result.addProperty("count", recipe.outputCount());
		entry.add("result", result);
		JsonObject data = recipe.recipeData();
		if (!data.isEmpty()) entry.add("recipeData", data);
		entry.addProperty("related", related);
		return entry;
	}

	/** One workstation's own cached recipes by family key (its slots as they are). */
	Map<WorkstationFamilies.Key, AiWorkstationRecipe> familyRecipes(String workstation) {
		return familyIndex.computeIfAbsent(workstation, name -> {
			Map<WorkstationFamilies.Key, AiWorkstationRecipe> byKey = new HashMap<>();
			for (AiWorkstationRecipe recipe : workstationRecipes.values()) {
				if (!recipe.signature().workstationName().equals(name)) continue;
				WorkstationFamilies.Key key = WorkstationFamilies.key(recipe.signature().ingredients(), null);
				if (key == null) continue;
				AiWorkstationRecipe previous = byKey.get(key);
				// Two processes of one station can share inputs; an accepted recipe beats a rejection, and a recipe
				// made for these exact inputs beats an alternate declared for another recipe.
				if (previous == null || previous.isRejected() && !recipe.isRejected()
						|| previous.isAlternate() && !recipe.isAlternate() && !recipe.isRejected()) {
					byKey.put(key, recipe);
				}
			}
			return byKey;
		});
	}

	/** Returns the recipe signature currently locking this placed workstation. */
	public Optional<WorkstationRecipeSignature> workstationLockSignature(ServerLevel level, BlockPos pos) {
		ActiveWorkstationJob job = workstationJob(level, pos);
		return job == null ? Optional.empty() : Optional.of(job.signature);
	}

	/** Returns the stable workstation slot IDs locked while this position's recipe is generated. */
	public Set<String> workstationLockedSlotIds(ServerLevel level, BlockPos pos) {
		ActiveWorkstationJob job = workstationJob(level, pos);
		return job == null ? Set.of() : job.lockedSlotIds;
	}

	/** Resolves locked slot IDs against the workstation's current data-defined slot order. */
	public Set<Integer> workstationLockedSlotIndexes(ServerLevel level, BlockPos pos) {
		ActiveWorkstationJob job = workstationJob(level, pos);
		if (job == null) return Set.of();
		DynamicContentDefinition definition = DynamicContentCatalog.find(job.signature.workstationName());
		if (definition == null || definition.workstation() == null) return Set.of();
		Set<Integer> result = new HashSet<>();
		for (int index = 0; index < definition.workstation().slots().size(); index++) {
			if (job.lockedSlotIds.contains(definition.workstation().slots().get(index).id())) result.add(index);
		}
		return Set.copyOf(result);
	}

	public boolean isWorkstationSlotLocked(ServerLevel level, BlockPos pos, int slotIndex) {
		ActiveWorkstationJob job = workstationJob(level, pos);
		if (job == null) return false;
		DynamicContentDefinition definition = DynamicContentCatalog.find(job.signature.workstationName());
		return definition != null && definition.workstation() != null && slotIndex >= 0
				&& slotIndex < definition.workstation().slots().size()
				&& job.lockedSlotIds.contains(definition.workstation().slots().get(slotIndex).id());
	}

	public boolean isWorkstationLocked(ServerLevel level, BlockPos pos) {
		return workstationJob(level, pos) != null;
	}

	public Optional<RecipeHolder<?>> findRecipeByKey(ResourceKey<Recipe<?>> key) {
		return Optional.ofNullable(recipesByKey.get(key));
	}

	Map<RecipeSignature, AiCraftingRecipe> viewerCraftingRecipes() {
		return Collections.unmodifiableMap(recipes);
	}

	Map<SmeltingRecipeSignature, AiSmeltingRecipe> viewerSmeltingRecipes() {
		return Collections.unmodifiableMap(smeltingRecipes);
	}

	Map<WorkstationRecipeSignature, AiWorkstationRecipe> viewerWorkstationRecipes() {
		return Collections.unmodifiableMap(workstationRecipes);
	}

	public boolean isSmeltingLocked(Container furnace) {
		if (furnaceLocks.containsKey(furnace)) return true;
		return !resumedFurnaceJobs.isEmpty() && relockResumedFurnace(furnace);
	}

	/** Adds every server-owned runtime recipe to a player's otherwise vanilla recipe book. */
	public void sendRecipeBookSnapshot(ServerPlayer player) {
		List<ClientboundRecipeBookAddPacket.Entry> entries = new ArrayList<>(recipes.size());
		for (Map.Entry<RecipeSignature, AiCraftingRecipe> entry : recipes.entrySet()) {
			ClientboundRecipeBookAddPacket.Entry bookEntry = recipeBookEntry(
					recipeDisplayIds.get(entry.getKey()), entry.getValue());
			if (bookEntry != null) entries.add(bookEntry);
		}
		if (!entries.isEmpty()) {
			player.connection.send(new ClientboundRecipeBookAddPacket(entries, false));
		}
	}

	/**
	 * Handles a click on one of the negative display IDs reserved for runtime
	 * recipes. Vanilla placement only understands recipes loaded by RecipeManager,
	 * so runtime recipes need an exact-component-aware placement path of their own.
	 */
	public boolean handleRecipeBookPlacement(ServerPlayer player, int containerId,
			RecipeDisplayId displayId, boolean useMaxItems) {
		AiCraftingRecipe recipe = recipesByDisplayId.get(displayId);
		if (recipe == null) return false;
		if (player.isSpectator() || player.isDeadOrDying()
				|| player.containerMenu.containerId != containerId
				|| !player.containerMenu.stillValid(player)
				|| !(player.containerMenu instanceof AbstractCraftingMenu menu)) {
			return true;
		}
		if (menu instanceof AiCraftingMenuAccess access && access.littleChemistry$getSharedTable() != null
				&& access.littleChemistry$getSharedTable().isLocked()) {
			return true;
		}

		RecipeSignature signature = recipe.signature();
		if (signature.width() > menu.getGridWidth() || signature.height() > menu.getGridHeight()) return true;
		List<Slot> grid = menu.getInputGridSlots();
		Inventory inventory = player.getInventory();
		UUID excludedPortableId = null;
		if (menu instanceof AiCraftingMenuAccess access) {
			SharedCraftingContainer table = access.littleChemistry$getSharedTable();
			if (table != null && table.isPortable()) excludedPortableId = table.portableId();
		}
		if (!player.isCreative() && !canReturnGridToInventory(inventory, grid)) return true;

		int availableCrafts = biggestCraftableStack(signature, inventory, grid, excludedPortableId);
		if (availableCrafts <= 0) {
			clearGridIntoInventory(inventory, grid);
			RecipeDisplay display = recipe.display().stream().findFirst().orElse(null);
			if (display != null) {
				player.connection.send(new ClientboundPlaceGhostRecipePacket(containerId, display));
			}
			return true;
		}

		boolean alreadyMatches = recipe.matches(craftingInput(menu, grid), player.level());
		int amount = useMaxItems ? availableCrafts : 1;
		if (!useMaxItems && alreadyMatches) {
			int smallestPlacedStack = grid.stream()
					.map(Slot::getItem)
					.filter(stack -> !stack.isEmpty())
					.mapToInt(ItemStack::getCount)
					.min()
					.orElse(0);
			amount = Math.min(availableCrafts, smallestPlacedStack + 1);
			if (amount <= smallestPlacedStack) return true;
		}

		clearGridIntoInventory(inventory, grid);
		int placedAmount = amount;
		UUID protectedPortableId = excludedPortableId;
		PlaceRecipeHelper.placeRecipe(menu.getGridWidth(), menu.getGridHeight(), signature.width(), signature.height(),
				signature.ingredients(), (ingredient, gridIndex, gridX, gridY) -> {
					if (!ingredient.isEmpty()) {
						grid.get(gridIndex).set(takeMatching(
								inventory, ingredient, placedAmount, protectedPortableId));
					}
				});
		inventory.setChanged();
		player.containerMenu.broadcastChanges();
		return true;
	}

	public boolean requestRecipe(ServerPlayer player, SharedCraftingContainer table) {
		if (table.isLocked()) {
			player.sendSystemMessage(error("This crafting grid is already waiting for the AI."));
			return false;
		}
		RecipeSignature signature = RecipeSignature.capture(table);
		if (signature == null) {
			if (CraftJudgeFlow.adviseTable(player, table)) return true;
			player.sendSystemMessage(error("Put ingredients in the crafting grid first."));
			return false;
		}
		if (server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, table.asCraftInput(), player.level()).isPresent()) {
			player.sendSystemMessage(error("That crafting grid already has a valid recipe."));
			return false;
		}
		// With the judge on, its flow runs the pre-checks (and shows the refusal on the grid).
		String rule = CraftJudgeFlow.enabled() ? null : CraftJudgeFlow.objection(player.level(), table);
		if (rule != null) {
			player.sendSystemMessage(error(rule));
			return false;
		}

		ActiveJob existing = jobs.get(signature);
		if (existing == null) existing = jobs.get(signature.mirrored());
		if (existing == null && activeJobCount() >= MAX_ACTIVE_JOBS) {
			player.sendSystemMessage(error("The AI is busy inventing other recipes. Try again shortly."));
			return false;
		}
		table.lock(existing == null ? signature : existing.signature);
		if (existing != null) {
			existing.tables.add(table);
			existing.requesters.add(player.getUUID());
			journalJoin(existing.journal, craftingLock(existing), player.getUUID());
			return true;
		}
		if (CraftJudgeFlow.enabled()) {
			CraftJudgeFlow.judgeTable(this, player, table, signature);
			return true;
		}
		return startCraftingJob(player, table, signature, null, null, null, null);
	}

	/**
	 * Starts the recipe job for a grid ({@code table} already locked to it, or null for the 2x2 inventory grid). A
	 * judged build passes its {@code craftRequest} context section, the station it was approved at, and the judge
	 * request and judgement to update when the job commits.
	 */
	boolean startCraftingJob(ServerPlayer player, SharedCraftingContainer table, RecipeSignature signature,
			JsonObject craftRequest, String station, com.yeyito.littlechemistry.crafting.judge.JudgeRequest judgeRequest,
			com.yeyito.littlechemistry.crafting.judge.Judgement judgement) {
		ActiveJob job = new ActiveJob(signature);
		if (table != null) job.tables.add(table);
		job.requesters.add(player.getUUID());
		job.station = station;
		job.judgeRequest = judgeRequest;
		job.judgement = judgement;
		jobs.put(signature, job);
		JsonObject context = signature.toAiContext();
		if (craftRequest != null && !craftRequest.isEmpty()) {
			context.add(com.yeyito.littlechemistry.ai.generation.CraftRequestSection.FIELD, craftRequest);
		}
		try {
			job.journal = journal("crafting", context, null, null, craftingLock(job), job.requesters);
			job.task = submitGeneration(job.promise, context, null, null, job.requesters, job.journal);
		} catch (Throwable submissionFailure) {
			finishJournal(job.journal);
			jobs.remove(signature);
			if (table != null) table.unlock(signature);
			player.sendSystemMessage(error("Could not start the recipe generation job."));
			LittleChemistry.LOGGER.error("Could not submit a recipe generation job", submissionFailure);
			return false;
		}

		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				discardPendingSource(generated);
				return;
			}
			server.execute(() -> complete(job, generated, failure));
		});
		return true;
	}

	/** Whether a crafting job is inventing a recipe for this grid. */
	boolean craftingJobRunning(RecipeSignature signature) {
		return jobs.containsKey(signature) || jobs.containsKey(signature.mirrored());
	}

	/** Adds a player to the running job for this grid (the 2x2 inventory grid joining one); false when none. */
	boolean joinCraftingJob(ServerPlayer player, RecipeSignature signature) {
		ActiveJob existing = jobs.get(signature);
		if (existing == null) existing = jobs.get(signature.mirrored());
		if (existing == null) return false;
		if (existing.requesters.add(player.getUUID())) journalJoin(existing.journal, craftingLock(existing), player.getUUID());
		return true;
	}

	boolean craftingBusy() {
		return activeJobCount() >= MAX_ACTIVE_JOBS;
	}

	/** Installs a granted recipe: the grid makes {@code count} of the existing {@code output} (approved at {@code station}). */
	void installGrantedRecipe(RecipeSignature signature, String output, int count, String station) throws IOException {
		List<CraftingIngredientUse> uses = CraftJudgeFlow.toolUses(signature.ingredients(), List.of());
		List<Integer> consumed = new ArrayList<>();
		for (CraftingIngredientUse use : new AiCraftingRecipe(signature, output, count, uses).ingredientUses()) {
			consumed.add(use == CraftingIngredientUse.KEEP || use == CraftingIngredientUse.DAMAGE ? 0 : 1);
		}
		ItemStack prototype = RecipeOutputs.prototype(output);
		if (prototype.isEmpty()) throw new IOException("The granted item " + output + " no longer exists");
		int fitted = Math.min(count, prototype.getMaxStackSize());
		Map<String, Integer> spent = new HashMap<>();
		Set<String> present = new HashSet<>();
		for (int index = 0; index < signature.ingredients().size(); index++) {
			ItemStack ingredient = signature.ingredients().get(index);
			if (ingredient.isEmpty()) continue;
			String identity = RecipeOutputs.identity(ingredient);
			present.add(identity);
			spent.merge(identity, consumed.get(index), Integer::sum);
		}
		String problem = RecipeOutputs.duplicationProblem(output, fitted, spent, present);
		if (problem != null) throw new IOException(problem);
		installRecipe(signature, output, fitted, uses, RecipeAlternates.NONE, new ArrayList<>(), station);
	}

	public boolean requestSmeltingRecipe(ServerPlayer player, Container furnace) {
		if (!(furnace instanceof FurnaceBlockEntity furnaceEntity)
				|| !(player.containerMenu instanceof AiFurnaceMenuAccess access)
				|| access.littleChemistry$getFurnaceContainer() != furnace
				|| furnaceEntity.getLevel() != player.level()
				|| player.level().getBlockEntity(furnaceEntity.getBlockPos()) != furnaceEntity
				|| !furnace.stillValid(player)) {
			player.sendSystemMessage(error("That furnace is no longer available."));
			return false;
		}
		if (isSmeltingLocked(furnace)) {
			player.sendSystemMessage(error("This furnace is already waiting for the AI."));
			return false;
		}
		SmeltingRecipeSignature signature = SmeltingRecipeSignature.fromStack(furnace.getItem(0));
		if (signature == null) {
			player.sendSystemMessage(error("Put an ingredient in the furnace first."));
			return false;
		}
		SingleRecipeInput input = new SingleRecipeInput(furnace.getItem(0));
		if (server.getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, player.level()).isPresent()) {
			player.sendSystemMessage(error("That ingredient already has a valid smelting recipe."));
			return false;
		}
		String tooDeep = StationTableWork.newItemRefusal(player.level(), furnaceEntity.getBlockPos(),
				List.of(furnace.getItem(0)));
		if (tooDeep != null) {
			player.sendSystemMessage(error(tooDeep));
			return false;
		}

		ActiveSmeltingJob existing = smeltingJobs.get(signature);
		if (existing == null && activeJobCount() >= MAX_ACTIVE_JOBS) {
			player.sendSystemMessage(error("The AI is busy inventing other recipes. Try again shortly."));
			return false;
		}
		SmeltingRecipeSignature lockSignature = existing == null ? signature : existing.signature;
		furnaceLocks.put(furnace, lockSignature);
		if (existing != null) {
			existing.furnaces.add(furnace);
			existing.requesters.add(player.getUUID());
			journalJoin(existing.journal, smeltingLock(existing), player.getUUID());
			return true;
		}

		ActiveSmeltingJob job = new ActiveSmeltingJob(signature);
		job.furnaces.add(furnace);
		job.requesters.add(player.getUUID());
		smeltingJobs.put(signature, job);
		try {
			JsonObject context = signature.toAiContext();
			job.journal = journal("smelting", context, null, null, smeltingLock(job), job.requesters);
			job.task = submitGeneration(job.promise, context, null, null, job.requesters, job.journal);
		} catch (Throwable submissionFailure) {
			finishJournal(job.journal);
			smeltingJobs.remove(signature);
			unlockFurnace(furnace, signature);
			player.sendSystemMessage(error("Could not start the smelting recipe generation job."));
			LittleChemistry.LOGGER.error("Could not submit a smelting recipe generation job", submissionFailure);
			return false;
		}

		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				discardPendingSource(generated);
				return;
			}
			server.execute(() -> completeSmelting(job, generated, failure));
		});
		return true;
	}

	/** Starts or joins a server-wide recipe job for one placed AI-defined workstation. */
	public boolean requestWorkstationRecipe(ServerPlayer player, DynamicBlockEntity workstation) {
		if (workstation == null || !workstation.isValidWorkstation(player)) {
			player.sendSystemMessage(error("That workstation is no longer available."));
			return false;
		}
		ServerLevel level = (ServerLevel) workstation.getLevel();
		if (level.getServer() != server) {
			player.sendSystemMessage(error("That workstation belongs to a different server."));
			return false;
		}
		BlockPos pos = workstation.getBlockPos();
		WorkstationKey workstationKey = WorkstationKey.of(level, pos);
		if (workstationJobs.containsKey(workstationKey)) {
			player.sendSystemMessage(error("This workstation is already waiting for the AI."));
			return false;
		}
		DynamicContentDefinition definition = workstation.workstationDefinition();
		WorkstationRecipeRequest request = workstation.captureWorkstationRecipe(player);
		WorkstationRecipeSignature signature;
		try {
			signature = WorkstationRecipeSignature.capture(definition, request, workstation);
		} catch (IllegalArgumentException invalid) {
			if (CraftJudgeFlow.adviseWorkstation(player, workstation, definition)) return true;
			player.sendSystemMessage(error("This workstation rejected its current inputs: " + safeMessage(invalid)));
			return false;
		}
		if (signature == null) {
			if (CraftJudgeFlow.adviseWorkstation(player, workstation, definition)) return true;
			player.sendSystemMessage(error("Put a valid set of ingredients in the workstation first."));
			return false;
		}
		if (findWorkstationRecipe(signature) != null) {
			player.sendSystemMessage(error("That workstation input already has a generated recipe."));
			return false;
		}
		// With the judge on, the ladder's verdict filter refuses it (naming the station it needs).
		String tooDeep = CraftJudgeFlow.enabled() ? null : StationTableWork.newItemRefusal(level, pos, signature.ingredients().stream()
				.map(WorkstationRecipeSignature.Ingredient::stack).toList());
		if (tooDeep != null) {
			player.sendSystemMessage(error(tooDeep));
			return false;
		}

		ActiveWorkstationJob existing = findWorkstationJob(signature);
		if (existing == null && activeJobCount() >= MAX_ACTIVE_JOBS) {
			player.sendSystemMessage(error("The AI is busy inventing other recipes. Try again shortly."));
			return false;
		}
		ActiveWorkstationJob job = existing == null ? new ActiveWorkstationJob(signature) : existing;
		job.workstations.add(workstationKey);
		workstationJobs.put(workstationKey, job);
		try {
			workstation.lockWorkstation(job.signature);
		} catch (RuntimeException lockFailure) {
			workstationJobs.remove(workstationKey, job);
			job.workstations.remove(workstationKey);
			player.sendSystemMessage(error("Could not lock that workstation for recipe generation."));
			LittleChemistry.LOGGER.error("Could not lock a workstation recipe generation job", lockFailure);
			return false;
		}
		job.requesters.add(player.getUUID());
		if (existing != null) {
			journalJoin(existing.journal, workstationLock(existing), player.getUUID());
			return true;
		}
		if (CraftJudgeFlow.enabled()) {
			CraftJudgeFlow.judgeWorkstation(player, workstation, definition, signature,
					craftRequest -> startWorkstationJob(player, job, workstationKey, definition, request, signature,
							craftRequest),
					() -> {
						removeWorkstationJob(job);
						finishLoadedWorkstation(workstationKey, signature, false);
					});
			return true;
		}
		return startWorkstationJob(player, job, workstationKey, definition, request, signature, null);
	}

	private boolean startWorkstationJob(ServerPlayer player, ActiveWorkstationJob job, WorkstationKey workstationKey,
			DynamicContentDefinition definition, WorkstationRecipeRequest request, WorkstationRecipeSignature signature,
			JsonObject craftRequest) {
		try {
			JsonObject context = signature.toAiContext(definition, request.aiContext());
			if (craftRequest != null && !craftRequest.isEmpty()) {
				context.add(com.yeyito.littlechemistry.ai.generation.CraftRequestSection.FIELD, craftRequest);
				if (craftRequest.has("goal")) job.goal = craftRequest.get("goal").getAsString();
			}
			JsonArray family = familyContext(definition, signature);
			if (!family.isEmpty()) context.add(com.yeyito.littlechemistry.ai.generation.RecipeVisualReferences.FAMILY_RECIPES_FIELD, family);
			String policy = definition.workstation().recipePolicy();
			JsonObject schema = definition.workstation().recipeDataSchema().schema();
			job.journal = journal("workstation", context, policy, schema, workstationLock(job), job.requesters);
			job.task = submitGeneration(job.promise, context, policy, schema, job.requesters, job.journal);
		} catch (Throwable submissionFailure) {
			finishJournal(job.journal);
			removeWorkstationJob(job);
			finishLoadedWorkstation(workstationKey, signature, false);
			player.sendSystemMessage(error("Could not start the workstation recipe generation job."));
			LittleChemistry.LOGGER.error("Could not submit a workstation recipe generation job", submissionFailure);
			return false;
		}
		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				discardPendingSource(generated);
				return;
			}
			server.execute(() -> completeWorkstation(job, generated, failure));
		});
		return true;
	}

	public void tableContentsChanged(SharedCraftingContainer table) {
		StationTableWork.changed(table);
		if (!table.isPortable()) {
			tablesDirty = true;
			com.yeyito.littlechemistry.crafting.display.TableDisplaySync.tableChanged(table.key());
		}
		tableViewStateChanged(table);
	}

	/** The items in a physical table's grid (shared stacks: copy before keeping them), or none. */
	public List<ItemStack> tableItems(TableKey key) {
		SharedCraftingContainer table = tables.get(key);
		return table == null ? List.of() : table.getItems();
	}

	/** Every physical table holding items. */
	public void forEachTableWithItems(java.util.function.Consumer<TableKey> action) {
		tables.forEach((key, table) -> {
			if (!table.isEmpty()) action.accept(key);
		});
	}

	void tableGenerationStateChanged(SharedCraftingContainer table) {
		StationTableWork.changed(table);
		if (table.isPortable()) {
			if (!table.hasViewers() && !table.isLocked()) {
				portableTables.remove(table.portableId(), table);
			}
			return;
		}
		if (table.hasGenerationParticles()) animatedTables.add(table);
		else animatedTables.remove(table);
		tablesDirty = true;
	}

	void tableViewerClosed(SharedCraftingContainer table) {
		if (table.isPortable()) {
			if (!table.hasViewers() && !table.isLocked()) {
				portableTables.remove(table.portableId(), table);
			}
			return;
		}
		if (!table.hasViewers() && !table.isLocked() && table.isEmpty() && tables.remove(table.key(), table)) {
			StationTableWork.removed(table);
			animatedTables.remove(table);
			tablesDirty = true;
		}
	}

	public void tableViewStateChanged(SharedCraftingContainer table) {
		for (CraftingMenu menu : table.viewers()) {
			menu.slotsChanged(table);
			menu.broadcastChanges();
		}
	}

	public void tableRemoved(ServerLevel level, BlockPos pos) {
		TableKey key = TableKey.of(level, pos);
		SharedCraftingContainer table = tables.remove(key);
		if (table == null) return;
		StationTableWork.removed(table);
		animatedTables.remove(table);
		for (ActiveJob job : jobs.values()) job.tables.remove(table);
		NonNullList<ItemStack> contents = table.drain();
		tablesDirty = true;
		com.yeyito.littlechemistry.crafting.display.TableDisplaySync.tableChanged(key);
		Containers.dropContents(level, pos, contents);
	}

	public void removeRecipesFor(Set<String> outputNames) throws IOException {
		cancelJobsReferencing(outputNames);
		stations.removeReferences(outputNames);
		Map<RecipeSignature, AiCraftingRecipe> updated = new LinkedHashMap<>(recipes);
		updated.entrySet().removeIf(entry -> outputNames.contains(entry.getValue().outputName())
				|| entry.getKey().referencesDynamicContent(outputNames));
		Map<SmeltingRecipeSignature, AiSmeltingRecipe> updatedSmelting = new LinkedHashMap<>(smeltingRecipes);
		updatedSmelting.entrySet().removeIf(entry -> outputNames.contains(entry.getValue().outputName())
				|| entry.getKey().referencesDynamicContent(outputNames));
		Map<WorkstationRecipeSignature, AiWorkstationRecipe> updatedWorkstations =
				new LinkedHashMap<>(workstationRecipes);
		updatedWorkstations.entrySet().removeIf(entry -> entry.getValue().referencesOutput(outputNames)
				|| entry.getKey().referencesDynamicContent(outputNames));
		if (updated.size() == recipes.size() && updatedSmelting.size() == smeltingRecipes.size()
				&& updatedWorkstations.size() == workstationRecipes.size()) return;
		List<RecipeDisplayId> removedDisplays = recipes.keySet().stream()
				.filter(signature -> !updated.containsKey(signature))
				.map(recipeDisplayIds::get)
				.filter(java.util.Objects::nonNull)
				.toList();
		saveRecipes(updated, updatedSmelting, updatedWorkstations);
		recipes.clear();
		recipes.putAll(updated);
		smeltingRecipes.clear();
		smeltingRecipes.putAll(updatedSmelting);
		workstationRecipes.clear();
		workstationRecipes.putAll(updatedWorkstations);
		workstationRecipesChanged();
		for (RecipeDisplayId displayId : removedDisplays) recipesByDisplayId.remove(displayId);
		recipeDisplayIds.keySet().removeIf(signature -> !updated.containsKey(signature));
		rebuildRecipeIndex();
		clearInvalidReadyTables();
		if (!removedDisplays.isEmpty()) {
			server.getPlayerList().broadcastAll(new ClientboundRecipeBookRemovePacket(removedDisplays));
		}
	}

	private void cancelJobsReferencing(Set<String> deletedNames) {
		for (ActiveJob job : List.copyOf(jobs.values())) {
			if (!job.signature.referencesDynamicContent(deletedNames) || !jobs.remove(job.signature, job)) continue;
			finishJournal(job.journal);
			if (job.task != null) job.task.cancel(true);
			notifyRequesters(job, error("Recipe generation stopped because one of its ingredients was deleted."));
			job.tables.forEach(table -> table.unlock(job.signature));
		}
		for (ActiveSmeltingJob job : List.copyOf(smeltingJobs.values())) {
			if (!job.signature.referencesDynamicContent(deletedNames)
					|| !smeltingJobs.remove(job.signature, job)) continue;
			finishJournal(job.journal);
			if (job.task != null) job.task.cancel(true);
			notifyRequesters(job.requesters,
					error("Smelting recipe generation stopped because its ingredient was deleted."));
			job.furnaces.forEach(furnace -> unlockFurnace(furnace, job.signature));
		}
		for (ActiveWorkstationJob job : new HashSet<>(workstationJobs.values())) {
			if (!job.signature.referencesDynamicContent(deletedNames)
					|| !removeWorkstationJob(job)) continue;
			finishJournal(job.journal);
			if (job.task != null) job.task.cancel(true);
			notifyRequesters(job.requesters,
					error("Workstation recipe generation stopped because the workstation or an ingredient was deleted."));
			job.workstations.forEach(key -> finishLoadedWorkstation(key, job.signature, false));
		}
	}

	private void complete(ActiveJob job, RecipeGenerationAgent.GeneratedRecipe generated, Throwable failure) {
		if (jobs.get(job.signature) != job) {
			discardPendingSource(generated);
			return;
		}
		DynamicContentManager contentManager = null;
		DynamicContentDefinition createdDefinition = null;
		Path recipeTransaction = null;
		boolean recipeReady = false;
		try {
			if (failure != null) {
				String message = safeMessage(failure);
				notifyResult(job.journal, job.requesters, error("The AI could not make this recipe: " + message));
				LittleChemistry.LOGGER.warn("AI recipe generation failed: {}", message);
				return;
			}
			if (job.signature.referencesUnavailableDynamicContent()) {
				notifyRequesters(job, error("A crafting ingredient was deleted while its recipe was being made."));
				return;
			}
			CraftingInput completedInput = CraftingInput.of(
					job.signature.width(), job.signature.height(), job.signature.ingredients());
			if (server.getRecipeManager().getRecipeFor(
					RecipeType.CRAFTING, completedInput, server.overworld()).isPresent()) {
				notifyRequesters(job, error("That crafting grid gained a recipe while the AI was working."));
				return;
			}
			if (generated.isExisting()) {
				AiCraftingRecipe reused = new AiCraftingRecipe(job.signature, generated.existingOutput(),
						generated.outputCount(), generated.ingredientUses());
				List<Integer> consumed = new ArrayList<>();
				for (CraftingIngredientUse use : reused.ingredientUses()) {
					consumed.add(use == CraftingIngredientUse.KEEP || use == CraftingIngredientUse.DAMAGE ? 0 : 1);
				}
				requireExistingResult(generated, job.signature.ingredients(), consumed);
				List<String> notes = new ArrayList<>();
				int before = recipes.size();
				installRecipe(job.signature, generated.existingOutput(), generated.outputCount(),
						CraftJudgeFlow.toolUses(job.signature.ingredients(), generated.ingredientUses()),
						generated.alternates(), notes, job.station);
				CraftJudgeFlow.built(server, job.judgeRequest, job.judgement, generated.existingOutput(),
						generated.outputCount(), job.requesters);
				notifyRequesters(job, existingResultMessage("Recipe found", generated)
						.append(alternatesNote(recipes.size() - before - 1)));
				logAlternateNotes(notes);
				recipeReady = true;
				return;
			}
			contentManager = DynamicContentManager.active();
			if (contentManager == null || !contentManager.belongsTo(server)) {
				notifyRequesters(job, error("The server stopped before the recipe could be added."));
				return;
			}
			String displayName = uniqueDisplayName(contentManager, generated.displayName());
			recipeTransaction = beginRecipeTransaction(displayName);
			createdDefinition = generated.armorSlot() == null
					? contentManager.createGenerated(generated.type(), displayName, generated.content())
					: contentManager.createGenerated(generated.type(), generated.armorSlot(), displayName, generated.content());
			List<String> notes = new ArrayList<>();
			int before = recipes.size();
			installRecipe(job.signature, createdDefinition.name(), generated.outputCount(),
					CraftJudgeFlow.toolUses(job.signature.ingredients(), generated.ingredientUses()),
					generated.alternates(), notes, job.station);
			CraftJudgeFlow.built(server, job.judgeRequest, job.judgement, createdDefinition.name(),
					generated.outputCount(), job.requesters);
			int alternatesAdded = recipes.size() - before - 1;
			com.yeyito.littlechemistry.space.InventionCredits.record(server, createdDefinition, job.requesters);
			finishRecipeTransactionQuietly(recipeTransaction);
			recipeTransaction = null;
			String quantity = generated.outputCount() == 1 ? "" : generated.outputCount() + " × ";
			notifyResult(job.journal, job.requesters, Component.literal("[Little Chemistry] Recipe invented: " + quantity)
					.withStyle(ChatFormatting.GREEN)
					.append(DynamicContentObjects.displayName(createdDefinition))
					.append(Component.literal(".").withStyle(ChatFormatting.GREEN))
					.append(alternatesNote(alternatesAdded)));
			logAlternateNotes(notes);
			recipeReady = true;
		} catch (Exception error) {
			boolean rolledBack = createdDefinition == null;
			if (createdDefinition != null && contentManager != null) {
				try {
					contentManager.delete(List.of(createdDefinition.name()));
					rolledBack = true;
				} catch (Exception rollbackFailure) {
					error.addSuppressed(rollbackFailure);
					LittleChemistry.LOGGER.error("Could not roll back dynamic content after recipe persistence failed", rollbackFailure);
				}
			}
			if (rolledBack) finishRecipeTransactionQuietly(recipeTransaction);
			String message = safeMessage(error);
			notifyRequesters(job, AiCraftingManager.error("Could not save the invented recipe: " + message));
			LittleChemistry.LOGGER.error("Could not commit an AI crafting recipe", error);
		} finally {
			discardPendingSource(generated);
			finishJournal(job.journal);
			jobs.remove(job.signature, job);
			resumedPortableJobs.values().removeIf(waiting -> waiting == job);
			boolean succeeded = recipeReady;
			job.tables.forEach(table -> table.finishGeneration(job.signature, succeeded));
			CraftJudgeFlow.refreshHands(server, job.requesters);
			if (job.judgement != null && job.judgement.goal() != null) {
				com.yeyito.littlechemistry.ai.judge.CraftJudging.releaseGoal(server, job.judgement.goal());
			}
		}
	}

	private void emitTableParticles() {
		Iterator<SharedCraftingContainer> iterator = animatedTables.iterator();
		while (iterator.hasNext()) {
			SharedCraftingContainer table = iterator.next();
			ParticleOptions particle;
			if (table.isLocked()) particle = ParticleTypes.CRIT;
			else if (table.isRecipeReady()) particle = ParticleTypes.HAPPY_VILLAGER;
			else {
				iterator.remove();
				continue;
			}

			ServerLevel level = server.getLevel(table.key().dimension());
			BlockPos pos = BlockPos.of(table.key().packedPos());
			if (level == null || !level.isLoaded(pos) || !(level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)
					|| level.getBlockState(pos).getBlock() instanceof com.yeyito.littlechemistry.ladder.BenchBlock)) continue;
			level.sendParticles(particle,
					pos.getX() + 0.5, pos.getY() + 1.08, pos.getZ() + 0.5,
					2, 0.32, 0.08, 0.32, 0.04);
		}
	}

	private void clearInvalidReadyTables() {
		List<SharedCraftingContainer> candidates = new ArrayList<>(animatedTables);
		candidates.addAll(portableTables.values());
		for (SharedCraftingContainer table : candidates) {
			if (!table.isRecipeReady()) continue;
			RecipeSignature signature = RecipeSignature.capture(table);
			AiCraftingRecipe recipe = signature == null ? null : recipes.get(signature);
			if (recipe == null && signature != null) recipe = recipes.get(signature.mirrored());
			if (recipe == null || !recipe.outputAvailable()) table.clearRecipeReady();
		}
	}

	private void installRecipe(RecipeSignature signature, String outputName, int outputCount,
			List<CraftingIngredientUse> ingredientUses) throws IOException {
		installRecipe(signature, outputName, outputCount, ingredientUses, RecipeAlternates.NONE, new ArrayList<>());
	}

	/** Installs a crafting recipe and the alternates the AI declared for the same result, in one save. */
	private void installRecipe(RecipeSignature signature, String outputName, int outputCount,
			List<CraftingIngredientUse> ingredientUses, RecipeAlternates alternates, List<String> notes)
			throws IOException {
		installRecipe(signature, outputName, outputCount, ingredientUses, alternates, notes, null);
	}

	private void installRecipe(RecipeSignature signature, String outputName, int outputCount,
			List<CraftingIngredientUse> ingredientUses, RecipeAlternates alternates, List<String> notes, String station)
			throws IOException {
		Map<RecipeSignature, AiCraftingRecipe> additions = new LinkedHashMap<>();
		additions.put(signature, new AiCraftingRecipe(signature, outputName, outputCount, ingredientUses, station));
		additions.putAll(planCraftingAlternates(signature, outputName, ingredientUses, alternates, notes));
		Map<RecipeSignature, AiCraftingRecipe> updated = new LinkedHashMap<>(recipes);
		updated.putAll(additions);
		saveRecipes(updated, smeltingRecipes);
		recipes.clear();
		recipes.putAll(updated);
		rebuildRecipeIndex();
		List<ClientboundRecipeBookAddPacket.Entry> bookEntries = new ArrayList<>();
		additions.forEach((added, recipe) -> {
			ClientboundRecipeBookAddPacket.Entry bookEntry = recipeBookEntry(assignRecipeDisplay(added, recipe), recipe);
			if (bookEntry != null) bookEntries.add(bookEntry);
		});
		if (!bookEntries.isEmpty()) {
			server.getPlayerList().broadcastAll(new ClientboundRecipeBookAddPacket(bookEntries, false));
		}
	}

	/**
	 * The crafting recipes a result's alternates add. A grid that already has a recipe keeps it: vanilla's, or a cached
	 * one for another result (noted), or one for this result (skipped quietly).
	 *
	 * @param output the stored result, or null while only previewing an invention whose name is not known yet
	 */
	private Map<RecipeSignature, AiCraftingRecipe> planCraftingAlternates(RecipeSignature original, String output,
			List<CraftingIngredientUse> uses, RecipeAlternates alternates, List<String> notes) {
		Map<RecipeSignature, AiCraftingRecipe> planned = new LinkedHashMap<>();
		for (RecipeAlternates.Alternate alternate : alternates.entries()) {
			RecipeSignature signature = RecipeAlternates.craftingSignature(alternate, original);
			String label = describe(alternate);
			if (signature == null) {
				notes.add(label + ": an input no longer exists; dropped.");
				continue;
			}
			if (signature.equals(original) || signature.equals(original.mirrored()) || planned.containsKey(signature)
					|| planned.containsKey(signature.mirrored())) {
				continue;
			}
			CraftingInput input = CraftingInput.of(signature.width(), signature.height(), signature.ingredients());
			if (server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, server.overworld()).isPresent()) {
				notes.add(label + ": a vanilla or datapack recipe already uses that grid, so it keeps its result; dropped.");
				continue;
			}
			AiCraftingRecipe cached = recipes.get(signature);
			if (cached == null) cached = recipes.get(signature.mirrored());
			if (cached != null) {
				if (output == null || !cached.outputName().equals(output)) {
					notes.add(label + ": that grid already makes " + RecipeOutputs.identity(cached.outputName())
							+ ", which wins; dropped.");
				}
				continue;
			}
			if (jobs.containsKey(signature) || jobs.containsKey(signature.mirrored())) {
				notes.add(label + ": the AI is already inventing that grid; dropped.");
				continue;
			}
			if (output == null) {
				planned.put(signature, null);
				continue;
			}
			try {
				AiCraftingRecipe recipe = new AiCraftingRecipe(signature, output, alternate.outputCount(),
						RecipeAlternates.craftingUses(alternate, original, signature, uses));
				if (recipe.outputStack().isEmpty()) {
					notes.add(label + ": " + alternate.outputCount() + " is more than the result stacks to; dropped.");
					continue;
				}
				planned.put(signature, recipe);
			} catch (IllegalArgumentException invalid) {
				notes.add(label + ": " + invalid.getMessage() + "; dropped.");
			}
		}
		return planned;
	}

	private static String describe(RecipeAlternates.Alternate alternate) {
		if (alternate.grid() != null) {
			return "Alternate " + alternate.width() + "x" + alternate.height() + " " + alternate.grid().stream()
					.map(item -> item.isEmpty() ? "_" : RecipeOutputs.identity(item)).toList();
		}
		List<String> swaps = new ArrayList<>();
		alternate.replace().forEach((slot, item) -> swaps.add(slot + "=" + RecipeOutputs.identity(item)));
		return "Alternate " + String.join(", ", swaps);
	}

	/**
	 * What {@code verify} tells the model about its alternates: how many would be cached now and which are dropped
	 * because the inputs already make something. Reads the caches on the server thread.
	 */
	public JsonObject previewAlternates(JsonObject context, RecipeAlternates alternates, String output) {
		java.util.function.Supplier<JsonObject> preview = () -> {
			List<String> notes = new ArrayList<>(alternates.notes());
			int kept;
			String type = context.has("recipeType") ? context.get("recipeType").getAsString() : "";
			if (type.equals("workstation")) {
				WorkstationRecipeSignature original = workstationSignatureFromContext(context);
				kept = original == null ? 0 : planWorkstationAlternates(original, output, 1, new JsonObject(),
						alternates, notes).size();
			} else {
				RecipeSignature original = craftingSignatureFromContext(context);
				kept = original == null ? 0 : planCraftingAlternates(original, output, List.of(), alternates, notes).size();
			}
			JsonObject summary = new JsonObject();
			summary.addProperty("kept", kept);
			if (!notes.isEmpty()) {
				JsonArray dropped = new JsonArray();
				notes.forEach(dropped::add);
				summary.add("notes", dropped);
			}
			return summary;
		};
		return server.isSameThread() ? preview.get() : server.submit(preview).join();
	}

	private static RecipeSignature craftingSignatureFromContext(JsonObject context) {
		try {
			int width = context.get("width").getAsInt();
			int height = context.get("height").getAsInt();
			List<ItemStack> stacks = new ArrayList<>();
			for (JsonElement element : context.getAsJsonArray("grid")) {
				String item = contextItem(element);
				stacks.add(item.isEmpty() ? ItemStack.EMPTY : RecipeOutputs.prototype(item));
			}
			return RecipeSignature.fromInput(CraftingInput.of(width, height, stacks));
		} catch (RuntimeException unreadable) {
			return null;
		}
	}

	private static WorkstationRecipeSignature workstationSignatureFromContext(JsonObject context) {
		try {
			String station = context.getAsJsonObject("workstation").get("contentId").getAsString();
			station = station.substring(station.indexOf(':') + 1);
			List<WorkstationRecipeSignature.Ingredient> ingredients = new ArrayList<>();
			for (JsonElement element : context.getAsJsonArray("ingredients")) {
				JsonObject ingredient = element.getAsJsonObject();
				if (ingredient.has("empty")) continue;
				ItemStack stack = RecipeOutputs.prototype(contextItem(ingredient));
				if (stack.isEmpty()) continue;
				ingredients.add(new WorkstationRecipeSignature.Ingredient(ingredient.get("slot").getAsString(), stack,
						ingredient.has("requiredCount") ? ingredient.get("requiredCount").getAsInt() : 1,
						WorkstationRecipeRequest.IngredientUse.valueOf((ingredient.has("use")
								? ingredient.get("use").getAsString() : "consume").toUpperCase(java.util.Locale.ROOT))));
			}
			String discriminator = context.has("cacheDiscriminator") ? context.get("cacheDiscriminator").getAsString() : "";
			return new WorkstationRecipeSignature(station, context.get("processId").getAsString(), discriminator,
					ingredients);
		} catch (RuntimeException unreadable) {
			return null;
		}
	}

	private static String contextItem(JsonElement element) {
		if (!(element instanceof JsonObject cell) || cell.has("empty")) return "";
		if (cell.has("dynamicContentId")) {
			String id = cell.get("dynamicContentId").getAsString();
			return id.substring(id.indexOf(':') + 1);
		}
		return cell.has("itemId") ? cell.get("itemId").getAsString() : "";
	}

	private void completeSmelting(ActiveSmeltingJob job, RecipeGenerationAgent.GeneratedRecipe generated,
			Throwable failure) {
		if (smeltingJobs.get(job.signature) != job) {
			discardPendingSource(generated);
			return;
		}
		DynamicContentManager contentManager = null;
		DynamicContentDefinition createdDefinition = null;
		Path recipeTransaction = null;
		try {
			if (failure != null) {
				String message = safeMessage(failure);
				notifyResult(job.journal, job.requesters, error("The AI could not make this smelting recipe: " + message));
				LittleChemistry.LOGGER.warn("AI smelting recipe generation failed: {}", message);
				return;
			}
			if (job.signature.referencesUnavailableDynamicContent()) {
				notifyRequesters(job.requesters, error("The smelting ingredient was deleted while its recipe was being made."));
				return;
			}
			if (server.getRecipeManager().getRecipeFor(RecipeType.SMELTING,
					new SingleRecipeInput(job.signature.ingredient()), server.overworld()).isPresent()) {
				notifyRequesters(job.requesters, error("That ingredient gained a smelting recipe while the AI was working."));
				return;
			}
			if (generated.isExisting()) {
				requireExistingResult(generated, List.of(job.signature.ingredient()), List.of(1));
				installSmeltingRecipe(job.signature, generated.existingOutput(), generated.outputCount());
				notifyRequesters(job.requesters, existingResultMessage("Smelting recipe found", generated));
				return;
			}
			contentManager = DynamicContentManager.active();
			if (contentManager == null || !contentManager.belongsTo(server)) {
				notifyRequesters(job.requesters, error("The server stopped before the smelting recipe could be added."));
				return;
			}
			String displayName = uniqueDisplayName(contentManager, generated.displayName());
			recipeTransaction = beginRecipeTransaction(displayName);
			createdDefinition = generated.armorSlot() == null
					? contentManager.createGenerated(generated.type(), displayName, generated.content())
					: contentManager.createGenerated(generated.type(), generated.armorSlot(), displayName, generated.content());
			installSmeltingRecipe(job.signature, createdDefinition.name(), generated.outputCount());
			com.yeyito.littlechemistry.space.InventionCredits.record(server, createdDefinition, job.requesters);
			finishRecipeTransactionQuietly(recipeTransaction);
			recipeTransaction = null;
			String quantity = generated.outputCount() == 1 ? "" : generated.outputCount() + " × ";
			notifyResult(job.journal, job.requesters, Component.literal("[Little Chemistry] Smelting recipe invented: " + quantity)
					.withStyle(ChatFormatting.GREEN)
					.append(DynamicContentObjects.displayName(createdDefinition))
					.append(Component.literal(".").withStyle(ChatFormatting.GREEN)));
		} catch (Exception error) {
			boolean rolledBack = createdDefinition == null;
			if (createdDefinition != null && contentManager != null) {
				try {
					contentManager.delete(List.of(createdDefinition.name()));
					rolledBack = true;
				} catch (Exception rollbackFailure) {
					error.addSuppressed(rollbackFailure);
					LittleChemistry.LOGGER.error("Could not roll back dynamic content after smelting recipe persistence failed",
							rollbackFailure);
				}
			}
			if (rolledBack) finishRecipeTransactionQuietly(recipeTransaction);
			String message = safeMessage(error);
			notifyRequesters(job.requesters, AiCraftingManager.error(
					"Could not save the invented smelting recipe: " + message));
			LittleChemistry.LOGGER.error("Could not commit an AI smelting recipe", error);
		} finally {
			discardPendingSource(generated);
			finishJournal(job.journal);
			smeltingJobs.remove(job.signature, job);
			resumedFurnaceJobs.values().removeIf(waiting -> waiting == job);
			job.furnaces.forEach(furnace -> unlockFurnace(furnace, job.signature));
		}
	}

	private void installSmeltingRecipe(SmeltingRecipeSignature signature, String outputName, int outputCount)
			throws IOException {
		Map<SmeltingRecipeSignature, AiSmeltingRecipe> updated = new LinkedHashMap<>(smeltingRecipes);
		AiSmeltingRecipe previous = updated.get(signature);
		ResourceKey<Recipe<?>> recipeKey = previous == null ? newSmeltingRecipeKey() : previous.recipeKey();
		updated.put(signature, new AiSmeltingRecipe(recipeKey, signature, outputName, outputCount,
				AiSmeltingRecipe.DEFAULT_EXPERIENCE, AiSmeltingRecipe.DEFAULT_COOKING_TIME));
		saveRecipes(recipes, updated);
		smeltingRecipes.clear();
		smeltingRecipes.putAll(updated);
		rebuildRecipeIndex();
	}

	private void completeWorkstation(ActiveWorkstationJob job,
			RecipeGenerationAgent.GeneratedRecipe generated, Throwable failure) {
		if (!isWorkstationJobActive(job)) {
			discardPendingSource(generated);
			return;
		}
		DynamicContentManager contentManager = null;
		DynamicContentDefinition createdDefinition = null;
		Path recipeTransaction = null;
		boolean recipeReady = false;
		try {
			if (failure != null) {
				String message = safeMessage(failure);
				notifyResult(job.journal, job.requesters,
						error("The AI could not make this workstation recipe: " + message));
				LittleChemistry.LOGGER.warn("AI workstation recipe generation failed: {}", message);
				return;
			}
			DynamicContentDefinition workstationDefinition = DynamicContentCatalog.find(job.signature.workstationName());
			if (workstationDefinition == null || workstationDefinition.workstation() == null
					|| job.signature.referencesUnavailableDynamicContent()) {
				notifyRequesters(job.requesters,
						error("The workstation or one of its ingredients was deleted while its recipe was being made."));
				return;
			}
			if (generated.isRejected()) {
				installWorkstationRejection(job.signature, generated.rejection());
				notifyRequesters(job.requesters,
						Component.literal("[Little Chemistry] Recipe rejected: ").withStyle(ChatFormatting.RED)
								.append(Component.literal(generated.rejection().description())
										.withStyle(ChatFormatting.GRAY)));
				recipeReady = true;
				return;
			}
			int outputCapacity = workstationDefinition.workstation().slots().stream()
					.filter(slot -> slot.role() == com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole.OUTPUT)
					.findFirst().orElseThrow(() -> new IllegalStateException("Workstation has no primary output slot"))
					.maxStack();
			if (generated.outputCount() > outputCapacity) {
				throw new IllegalArgumentException("Generated workstation output count exceeds the primary output capacity");
			}
			workstationDefinition.workstation().recipeDataSchema().validateValue(generated.recipeData());
			if (generated.isExisting()) {
				List<ItemStack> stacks = new ArrayList<>();
				List<Integer> consumed = new ArrayList<>();
				for (WorkstationRecipeSignature.Ingredient ingredient : job.signature.ingredients()) {
					stacks.add(ingredient.stack());
					consumed.add(ingredient.use() == WorkstationRecipeRequest.IngredientUse.CONSUME
							? ingredient.count() : 0);
				}
				requireExistingResult(generated, stacks, consumed);
				List<String> notes = new ArrayList<>();
				int before = workstationRecipes.size();
				installWorkstationRecipe(job.signature, generated.existingOutput(), generated.outputCount(),
						generated.recipeData(), generated.alternates(), notes);
				notifyRequesters(job.requesters, existingResultMessage("Workstation recipe found", generated)
						.append(alternatesNote(workstationRecipes.size() - before - 1)));
				logAlternateNotes(notes);
				recipeReady = true;
				return;
			}
			contentManager = DynamicContentManager.active();
			if (contentManager == null || !contentManager.belongsTo(server)) {
				notifyRequesters(job.requesters, error("The server stopped before the workstation recipe could be added."));
				return;
			}
			String displayName = uniqueDisplayName(contentManager, generated.displayName());
			recipeTransaction = beginRecipeTransaction(displayName);
			createdDefinition = generated.armorSlot() == null
					? contentManager.createGenerated(generated.type(), displayName, generated.content())
					: contentManager.createGenerated(generated.type(), generated.armorSlot(), displayName, generated.content());
			List<String> notes = new ArrayList<>();
			int before = workstationRecipes.size();
			installWorkstationRecipe(job.signature, createdDefinition.name(), generated.outputCount(),
					generated.recipeData(), generated.alternates(), notes);
			int alternatesAdded = workstationRecipes.size() - before - 1;
			com.yeyito.littlechemistry.space.InventionCredits.record(server, createdDefinition, job.requesters);
			finishRecipeTransactionQuietly(recipeTransaction);
			recipeTransaction = null;
			String quantity = generated.outputCount() == 1 ? "" : generated.outputCount() + " × ";
			notifyResult(job.journal, job.requesters,
					Component.literal("[Little Chemistry] Workstation recipe invented: " + quantity)
							.withStyle(ChatFormatting.GREEN)
							.append(DynamicContentObjects.displayName(createdDefinition))
							.append(Component.literal(".").withStyle(ChatFormatting.GREEN))
							.append(alternatesNote(alternatesAdded)));
			logAlternateNotes(notes);
			recipeReady = true;
		} catch (Exception error) {
			boolean rolledBack = createdDefinition == null;
			if (createdDefinition != null && contentManager != null) {
				try {
					contentManager.delete(List.of(createdDefinition.name()));
					rolledBack = true;
				} catch (Exception rollbackFailure) {
					error.addSuppressed(rollbackFailure);
					LittleChemistry.LOGGER.error(
							"Could not roll back dynamic content after workstation recipe persistence failed",
							rollbackFailure);
				}
			}
			if (rolledBack) finishRecipeTransactionQuietly(recipeTransaction);
			String message = safeMessage(error);
			notifyRequesters(job.requesters,
					AiCraftingManager.error("Could not save the invented workstation recipe: " + message));
			LittleChemistry.LOGGER.error("Could not commit an AI workstation recipe", error);
		} finally {
			discardPendingSource(generated);
			finishJournal(job.journal);
			removeWorkstationJob(job);
			boolean succeeded = recipeReady;
			job.workstations.forEach(key -> finishLoadedWorkstation(key, job.signature, succeeded));
			if (job.goal != null) com.yeyito.littlechemistry.ai.judge.CraftJudging.releaseGoal(server, job.goal);
		}
	}

	private void installWorkstationRecipe(WorkstationRecipeSignature signature, String outputName,
			int outputCount, JsonObject recipeData) throws IOException {
		installWorkstationRecipe(signature, outputName, outputCount, recipeData, RecipeAlternates.NONE, new ArrayList<>());
	}

	/** Installs a workstation recipe and the alternates the AI declared for the same result, in one save. */
	private void installWorkstationRecipe(WorkstationRecipeSignature signature, String outputName,
			int outputCount, JsonObject recipeData, RecipeAlternates alternates, List<String> notes) throws IOException {
		Map<WorkstationRecipeSignature, AiWorkstationRecipe> updated = new LinkedHashMap<>(workstationRecipes);
		updated.put(signature, new AiWorkstationRecipe(signature, outputName, outputCount, recipeData));
		updated.putAll(planWorkstationAlternates(signature, outputName, outputCount, recipeData, alternates, notes));
		installWorkstationRecipes(updated);
	}

	/**
	 * The workstation recipes a result's alternates add (same process, counts, uses and recipeData; other items). Inputs
	 * that already make something here, or in a station this one shares recipes from, keep that recipe.
	 */
	private Map<WorkstationRecipeSignature, AiWorkstationRecipe> planWorkstationAlternates(
			WorkstationRecipeSignature original, String output, int outputCount, JsonObject recipeData,
			RecipeAlternates alternates, List<String> notes) {
		Map<WorkstationRecipeSignature, AiWorkstationRecipe> planned = new LinkedHashMap<>();
		Map<WorkstationFamilies.Key, AiWorkstationRecipe> own = familyRecipes(original.workstationName());
		Set<WorkstationFamilies.Key> keys = new HashSet<>();
		keys.add(WorkstationFamilies.key(original.ingredients(), null));
		for (RecipeAlternates.Alternate alternate : alternates.entries()) {
			String label = describe(alternate);
			WorkstationRecipeSignature signature = RecipeAlternates.workstationSignature(alternate, original);
			if (signature == null) {
				notes.add(label + ": an input no longer exists; dropped.");
				continue;
			}
			WorkstationFamilies.Key key = WorkstationFamilies.key(signature.ingredients(), null);
			if (key == null || !keys.add(key)) continue;
			AiWorkstationRecipe existing = workstationRecipes.get(signature);
			if (existing == null) existing = own.get(key);
			if (existing == null) existing = inheritedWorkstationRecipe(signature);
			if (existing != null) {
				if (existing.isRejected()) {
					notes.add(label + ": those inputs were already rejected here, which stands; dropped.");
				} else if (output == null || !existing.outputName().equals(output)) {
					notes.add(label + ": those inputs already make " + RecipeOutputs.identity(existing.outputName())
							+ ", which wins; dropped.");
				}
				continue;
			}
			if (output == null) {
				planned.put(signature, null);
				continue;
			}
			if (RecipeOutputs.stack(output, alternate.outputCount()).isEmpty()) {
				notes.add(label + ": " + alternate.outputCount() + " is more than the result stacks to; dropped.");
				continue;
			}
			planned.put(signature, new AiWorkstationRecipe(signature, output, alternate.outputCount(), recipeData, true));
		}
		return planned;
	}

	private void installWorkstationRejection(WorkstationRecipeSignature signature,
			WorkstationRecipeRejection rejection) throws IOException {
		Map<WorkstationRecipeSignature, AiWorkstationRecipe> updated = new LinkedHashMap<>(workstationRecipes);
		updated.put(signature, AiWorkstationRecipe.rejected(signature, rejection));
		installWorkstationRecipes(updated);
	}

	private void installWorkstationRecipes(Map<WorkstationRecipeSignature, AiWorkstationRecipe> updated)
			throws IOException {
		saveRecipes(recipes, smeltingRecipes, updated);
		workstationRecipes.clear();
		workstationRecipes.putAll(updated);
		workstationRecipesChanged();
	}

	/** Checks, on the server thread, that an existing result still exists and does not duplicate an ingredient. */
	static void requireExistingResult(RecipeGenerationAgent.GeneratedRecipe generated, List<ItemStack> ingredients,
			List<Integer> consumedCounts) {
		String output = generated.existingOutput();
		ItemStack prototype = RecipeOutputs.prototype(output);
		if (prototype.isEmpty()) {
			throw new IllegalArgumentException("The existing result " + output + " no longer exists");
		}
		if (generated.outputCount() > prototype.getMaxStackSize()) {
			throw new IllegalArgumentException("The existing result stacks to only " + prototype.getMaxStackSize());
		}
		Map<String, Integer> consumed = new HashMap<>();
		Set<String> present = new HashSet<>();
		for (int index = 0; index < ingredients.size(); index++) {
			ItemStack ingredient = ingredients.get(index);
			if (ingredient.isEmpty()) continue;
			String identity = RecipeOutputs.identity(ingredient);
			present.add(identity);
			consumed.merge(identity, consumedCounts.get(index), Integer::sum);
		}
		String problem = RecipeOutputs.duplicationProblem(output, generated.outputCount(), consumed, present);
		if (problem != null) throw new IllegalArgumentException(problem);
	}

	private static Component alternatesNote(int added) {
		if (added <= 0) return Component.empty();
		return Component.literal(" Also made from " + added + " other input set" + (added == 1 ? "" : "s")
				+ " (see the recipe viewer).").withStyle(ChatFormatting.GRAY);
	}

	private static void logAlternateNotes(List<String> notes) {
		for (String note : notes) LittleChemistry.LOGGER.info("Recipe alternates: {}", note);
	}

	static net.minecraft.network.chat.MutableComponent existingResultMessage(String what, RecipeGenerationAgent.GeneratedRecipe generated) {
		ItemStack result = RecipeOutputs.stack(generated.existingOutput(), generated.outputCount());
		String quantity = generated.outputCount() == 1 ? "" : generated.outputCount() + " × ";
		return Component.literal("[Little Chemistry] " + what + ": " + quantity).withStyle(ChatFormatting.GREEN)
				.append(result.isEmpty() ? Component.literal(generated.existingOutput()) : result.getHoverName())
				.append(Component.literal(".").withStyle(ChatFormatting.GREEN));
	}

	static void discardPendingSource(RecipeGenerationAgent.GeneratedRecipe generated) {
		if (generated != null && generated.content() != null) GenerationWorkspace.discardPending(generated.content());
	}

	Path beginRecipeTransaction(String displayName) throws IOException {
		String identifier = DynamicContentManager.normalizeIdentifier(
				DynamicContentManager.normalizeDisplayName(displayName));
		Files.createDirectories(recipeTransactionsDirectory);
		Path transaction = recipeTransactionsDirectory.resolve(UUID.randomUUID() + ".json");
		JsonObject manifest = new JsonObject();
		manifest.addProperty("contentId", identifier);
		writeAtomically(transaction, manifest);
		return transaction;
	}

	private void finishRecipeTransaction(Path transaction) throws IOException {
		if (transaction == null) return;
		Files.deleteIfExists(transaction);
		try {
			Files.deleteIfExists(recipeTransactionsDirectory);
		} catch (java.nio.file.DirectoryNotEmptyException ignored) {
		}
	}

	void finishRecipeTransactionQuietly(Path transaction) {
		try {
			finishRecipeTransaction(transaction);
		} catch (IOException cleanupFailure) {
			LittleChemistry.LOGGER.warn("Could not clear a completed AI recipe transaction journal", cleanupFailure);
		}
	}

	private void recoverRecipeTransactions() throws IOException {
		if (!Files.isDirectory(recipeTransactionsDirectory)) return;
		DynamicContentManager contentManager = DynamicContentManager.active();
		try (var paths = Files.list(recipeTransactionsDirectory)) {
			for (Path transaction : paths.filter(Files::isRegularFile).toList()) {
				String contentId;
				try {
					JsonObject manifest = JsonParser.parseString(Files.readString(
							transaction, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
					contentId = manifest.get("contentId").getAsString();
					if (!contentId.matches("[a-z0-9_]{1,64}")) throw new IllegalArgumentException("invalid content ID");
				} catch (RuntimeException malformed) {
					Files.deleteIfExists(transaction);
					continue;
				}
				boolean recipeCommitted = recipes.values().stream().anyMatch(recipe -> recipe.outputName().equals(contentId))
						|| smeltingRecipes.values().stream().anyMatch(recipe -> recipe.outputName().equals(contentId))
						|| stations.hasOutput(contentId)
						|| workstationRecipes.values().stream().anyMatch(recipe ->
							recipe.outputName() != null && recipe.outputName().equals(contentId));
				if (!recipeCommitted && contentManager != null && contentManager.containsName(contentId)) {
					try {
						contentManager.delete(List.of(contentId));
					} catch (RuntimeException rollbackFailure) {
						throw new IOException("Could not roll back interrupted AI recipe content '" + contentId + "'",
								rollbackFailure);
					}
				}
				Files.deleteIfExists(transaction);
			}
		}
		try {
			Files.deleteIfExists(recipeTransactionsDirectory);
		} catch (java.nio.file.DirectoryNotEmptyException ignored) {
		}
	}

	static String uniqueDisplayName(DynamicContentManager manager, String requested) {
		String base = DynamicContentManager.normalizeDisplayName(requested);
		if (!manager.containsName(base)) return base;
		for (int suffix = 2; suffix < 10_000; suffix++) {
			String ending = " " + suffix;
			String trimmed = base.substring(0, Math.min(base.length(), 64 - ending.length())).stripTrailing();
			String candidate = trimmed + ending;
			if (!manager.containsName(candidate)) return candidate;
		}
		throw new IllegalArgumentException("Could not choose a unique generated content name");
	}

	private void notifyRequesters(ActiveJob job, Component message) {
		notifyRequesters(job.requesters, message);
	}

	/**
	 * A job's outcome. A job carried over a restart usually ends before its requesters have rejoined, so they hear it
	 * when they next join.
	 */
	private void notifyResult(GenerationJob journal, Set<UUID> requesters, Component message) {
		if (journal != null && journal.resumed()) GenerationJobs.tell(server, Set.copyOf(requesters), message, () -> true);
		else notifyRequesters(requesters, message);
	}

	void notifyRequesters(Set<UUID> requesters, Component message) {
		for (UUID playerId : requesters) {
			ServerPlayer player = server.getPlayerList().getPlayer(playerId);
			if (player != null) player.sendSystemMessage(message);
		}
	}

	Future<?> submitGeneration(CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise,
			JsonObject context) {
		return submitGeneration(promise, context, null, null, null, null);
	}

	/** As above; {@code requesters} (read on the server thread) hear the job's progress notices. */
	Future<?> submitGeneration(CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise,
			JsonObject context, Set<UUID> requesters) {
		return submitGeneration(promise, context, null, null, requesters, null);
	}

	/** As above, journaled as {@code journal} (null: not carried over a restart). */
	Future<?> submitGeneration(CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise,
			JsonObject context, String workstationPolicy, JsonObject recipeDataSchema, Set<UUID> requesters,
			GenerationJob journal) {
		java.util.function.Consumer<String> notice = requesters == null ? null : message -> server.execute(() ->
				notifyRequesters(requesters, Component.literal("[Little Chemistry] " + message)
						.withStyle(ChatFormatting.GRAY)));
		return GENERATION_EXECUTOR.submit(() -> {
			try {
				promise.complete(new RecipeGenerationAgent().generate(
						context, workstationPolicy, recipeDataSchema, notice, journal));
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				promise.completeExceptionally(interrupted);
			} catch (Throwable failure) {
				promise.completeExceptionally(failure);
			}
		});
	}

	private int activeJobCount() {
		return jobs.size() + smeltingJobs.size() + new HashSet<>(workstationJobs.values()).size() + stations.activeJobs();
	}

	private ActiveWorkstationJob workstationJob(ServerLevel level, BlockPos pos) {
		if (level == null || pos == null || level.getServer() != server) return null;
		return workstationJobs.get(WorkstationKey.of(level, pos));
	}

	private ActiveWorkstationJob findWorkstationJob(WorkstationRecipeSignature signature) {
		for (ActiveWorkstationJob job : workstationJobs.values()) {
			if (job.signature.equals(signature)) return job;
		}
		return null;
	}

	private boolean isWorkstationJobActive(ActiveWorkstationJob job) {
		for (WorkstationKey key : job.workstations) {
			if (workstationJobs.get(key) == job) return true;
		}
		return false;
	}

	private boolean removeWorkstationJob(ActiveWorkstationJob job) {
		boolean removed = false;
		for (WorkstationKey key : job.workstations) {
			if (workstationJobs.remove(key, job)) removed = true;
		}
		return removed;
	}

	private void finishLoadedWorkstation(WorkstationKey key, WorkstationRecipeSignature signature,
			boolean succeeded) {
		ServerLevel level = server.getLevel(key.dimension());
		if (level == null) return;
		BlockPos pos = BlockPos.of(key.packedPos());
		if (!level.isLoaded(pos)) return;
		if (level.getBlockEntity(pos) instanceof DynamicBlockEntity workstation) {
			Identifier contentId = workstation.contentId();
			if (contentId != null && LittleChemistry.MOD_ID.equals(contentId.getNamespace())
					&& signature.workstationName().equals(contentId.getPath())) {
				workstation.finishWorkstationGeneration(signature, succeeded);
			}
		}
	}

	private void unlockFurnace(Container furnace, SmeltingRecipeSignature signature) {
		furnaceLocks.remove(furnace, signature);
	}

	private RecipeHolder<CraftingRecipe> craftingHolder(AiCraftingRecipe recipe) {
		ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE,
				LittleChemistry.id("ai/" + Integer.toUnsignedString(recipe.signature().hashCode(), 16)
						+ "_" + RecipeOutputs.pathSegment(recipe.outputName())));
		return new RecipeHolder<>(key, recipe);
	}

	private RecipeHolder<SmeltingRecipe> smeltingHolder(AiSmeltingRecipe recipe) {
		return new RecipeHolder<>(recipe.recipeKey(), recipe);
	}

	private ResourceKey<Recipe<?>> newSmeltingRecipeKey() {
		ResourceKey<Recipe<?>> key;
		do {
			key = ResourceKey.create(Registries.RECIPE,
					LittleChemistry.id("ai/smelting/" + UUID.randomUUID()));
		} while (hasSmeltingRecipeKey(key));
		return key;
	}

	private boolean hasSmeltingRecipeKey(ResourceKey<Recipe<?>> key) {
		return smeltingRecipes.values().stream().anyMatch(recipe -> recipe.recipeKey().equals(key));
	}

	private ResourceKey<Recipe<?>> legacySmeltingRecipeKey(SmeltingRecipeSignature signature, String outputName) {
		return ResourceKey.create(Registries.RECIPE,
				LittleChemistry.id("ai/smelting_" + Integer.toUnsignedString(signature.hashCode(), 16)
						+ "_" + RecipeOutputs.pathSegment(outputName)));
	}

	void rebuildRecipeIndex() {
		com.yeyito.littlechemistry.station.CraftingDepth.invalidate();
		recipesByKey.clear();
		for (AiCraftingRecipe recipe : recipes.values()) {
			RecipeHolder<CraftingRecipe> holder = craftingHolder(recipe);
			recipesByKey.put(holder.id(), holder);
		}
		for (AiSmeltingRecipe recipe : smeltingRecipes.values()) {
			RecipeHolder<SmeltingRecipe> holder = smeltingHolder(recipe);
			recipesByKey.put(holder.id(), holder);
		}
		stations.index(recipesByKey);
	}

	private boolean pruneUnavailableRecipes() {
		boolean craftingRemoved = recipes.entrySet().removeIf(entry ->
				!RecipeOutputs.available(entry.getValue().outputName())
						|| entry.getKey().referencesUnavailableDynamicContent()
						|| !entry.getKey().hasCurrentVisualReferences());
		boolean smeltingRemoved = smeltingRecipes.entrySet().removeIf(entry ->
				!RecipeOutputs.available(entry.getValue().outputName())
						|| entry.getKey().referencesUnavailableDynamicContent()
						|| !entry.getKey().hasCurrentVisualReferences());
		boolean workstationRemoved = workstationRecipes.entrySet().removeIf(entry -> {
			DynamicContentDefinition workstation = DynamicContentCatalog.find(entry.getKey().workstationName());
			int capacity = workstation == null || workstation.workstation() == null ? 0
					: workstation.workstation().slots().stream()
					.filter(slot -> slot.role() == com.yeyito.littlechemistry.content.DynamicWorkstationSlotRole.OUTPUT)
					.mapToInt(com.yeyito.littlechemistry.content.DynamicWorkstationSlot::maxStack)
					.findFirst().orElse(0);
			return !entry.getValue().outputAvailable() || entry.getValue().outputCount() > capacity
					|| entry.getKey().referencesUnavailableDynamicContent()
					|| !entry.getKey().hasCurrentVisualReferences();
		});
		return craftingRemoved || smeltingRemoved || workstationRemoved;
	}

	private void loadTables() throws IOException {
		if (!Files.isRegularFile(tablesFile)) return;
		JsonObject root = parseObject(tablesFile);
		int format = requireFormat(root, 1, TABLES_FORMAT);
		JsonArray encodedTables = root.getAsJsonArray("tables");
		if (encodedTables == null || encodedTables.size() > 100_000) throw new IOException("Invalid shared crafting table list");
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		for (JsonElement element : encodedTables) {
			if (!(element instanceof JsonObject encoded)) throw new IOException("Invalid shared crafting table entry");
			ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION,
					Identifier.parse(encoded.get("dimension").getAsString()));
			TableKey key = new TableKey(dimension, encoded.get("pos").getAsLong());
			JsonArray encodedItems = encoded.getAsJsonArray("items");
			if (encodedItems == null || encodedItems.size() != 9) throw new IOException("Invalid shared crafting table inventory");
			List<ItemStack> items = new ArrayList<>(9);
			for (JsonElement encodedItem : encodedItems) {
				items.add(ItemStack.OPTIONAL_CODEC.parse(ops, encodedItem).getOrThrow(IOException::new));
			}
			boolean recipeReady = format >= 2 && encoded.has("recipeReady")
					&& encoded.get("recipeReady").getAsBoolean();
			SharedCraftingContainer table = SharedCraftingContainer.physical(this, key, items, recipeReady);
			tables.put(key, table);
			if (table.hasGenerationParticles()) animatedTables.add(table);
		}
	}

	private void loadRecipes() throws IOException {
		if (!Files.isRegularFile(recipesFile)) return;
		JsonObject root = parseObject(recipesFile);
		int format = requireFormat(root, 1, RECIPES_FORMAT_EXISTING_RESULTS);
		if (format < RECIPES_FORMAT) recipesNeedRewrite = true;
		JsonArray encodedRecipes = root.getAsJsonArray("recipes");
		if (encodedRecipes == null || encodedRecipes.size() > 100_000) throw new IOException("Invalid AI recipe list");
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		for (JsonElement element : encodedRecipes) {
			if (!(element instanceof JsonObject encoded)) throw new IOException("Invalid AI recipe entry");
			String type = format >= 3 ? encoded.get("type").getAsString() : "crafting";
			boolean rejected = format >= 5 && "workstation".equals(type) && encoded.has("rejection");
			if (rejected && (encoded.has("output") || encoded.has("outputCount") || encoded.has("recipeData"))) {
				throw new IOException("Rejected AI workstation recipe cannot contain an output");
			}
			String output = rejected ? null : encoded.get("output").getAsString();
			if (!rejected && (!RecipeOutputs.isValidStoredOutput(output)
					|| RecipeOutputs.isRegistryOutput(output) && format < RECIPES_FORMAT_EXISTING_RESULTS)) {
				throw new IOException("Invalid AI recipe output identifier");
			}
			double rawOutputCount = rejected ? 1.0
					: format >= 2 && encoded.has("outputCount") ? encoded.get("outputCount").getAsDouble() : 1.0;
			if (!Double.isFinite(rawOutputCount) || rawOutputCount != Math.rint(rawOutputCount)
					|| rawOutputCount < 1 || rawOutputCount > 64) {
				throw new IOException("Invalid AI recipe output count");
			}
			int outputCount = (int) rawOutputCount;
			switch (type) {
				case "crafting" -> {
					int width = encoded.get("width").getAsInt();
					int height = encoded.get("height").getAsInt();
					JsonArray encodedIngredients = encoded.getAsJsonArray("ingredients");
					if (encodedIngredients == null || encodedIngredients.size() != width * height) {
						throw new IOException("Invalid AI crafting recipe ingredients");
					}
					List<ItemStack> ingredients = new ArrayList<>(encodedIngredients.size());
					for (JsonElement ingredient : encodedIngredients) {
						ingredients.add(ItemStack.OPTIONAL_CODEC.parse(ops, ingredient).getOrThrow(IOException::new));
					}
					String visualDigest = format >= 6 ? encoded.get("visualReferenceDigest").getAsString() : null;
					RecipeSignature signature = new RecipeSignature(width, height, ingredients, visualDigest);
					if (visualDigest != null && !visualDigest.equals(signature.visualReferenceDigest())) {
						recipesNeedRewrite = true;
					}
					List<CraftingIngredientUse> ingredientUses = List.of();
					if (format >= 7) {
						JsonArray encodedUses = encoded.getAsJsonArray("ingredientUses");
						if (encodedUses == null || encodedUses.size() != ingredients.size()) {
							throw new IOException("Invalid AI crafting ingredient uses");
						}
						List<CraftingIngredientUse> decodedUses = new ArrayList<>(encodedUses.size());
						for (JsonElement use : encodedUses) {
							try {
								decodedUses.add(CraftingIngredientUse.parse(use.getAsString()));
							} catch (RuntimeException invalid) {
								throw new IOException("Invalid AI crafting ingredient use", invalid);
							}
						}
						ingredientUses = List.copyOf(decodedUses);
					}
					try {
						// Two saved recipes can share an identity (older saves matched invented items by every
						// component); the first one invented keeps the grid.
						String station = encoded.has("station") ? encoded.get("station").getAsString() : null;
						if (recipes.putIfAbsent(signature,
								new AiCraftingRecipe(signature, output, outputCount, ingredientUses, station)) != null) {
							recipesNeedRewrite = true;
						}
					} catch (IllegalArgumentException invalid) {
						throw new IOException("Invalid AI crafting ingredient uses", invalid);
					}
				}
				case "smelting" -> {
					JsonElement encodedIngredient = encoded.get("ingredient");
					if (encodedIngredient == null) throw new IOException("Invalid AI smelting recipe ingredient");
					ItemStack ingredient = ItemStack.OPTIONAL_CODEC.parse(ops, encodedIngredient)
							.getOrThrow(IOException::new);
					if (ingredient.isEmpty()) throw new IOException("Invalid empty AI smelting recipe ingredient");
					String visualDigest = format >= 6 ? encoded.get("visualReferenceDigest").getAsString() : null;
					SmeltingRecipeSignature signature = new SmeltingRecipeSignature(ingredient, visualDigest);
					if (visualDigest != null && !visualDigest.equals(signature.visualReferenceDigest())) {
						recipesNeedRewrite = true;
					}
					ResourceKey<Recipe<?>> recipeKey = readSmeltingRecipeKey(encoded, signature, output);
					if (!encoded.has("experience") || !encoded.has("cookingTime")) recipesNeedRewrite = true;
					float experience = encoded.has("experience") ? encoded.get("experience").getAsFloat()
							: AiSmeltingRecipe.DEFAULT_EXPERIENCE;
					int cookingTime = encoded.has("cookingTime") ? encoded.get("cookingTime").getAsInt()
							: AiSmeltingRecipe.DEFAULT_COOKING_TIME;
					if (!Float.isFinite(experience) || experience < 0.0F) {
						throw new IOException("Invalid AI smelting recipe experience");
					}
					if (cookingTime < 1 || cookingTime > Short.MAX_VALUE) {
						throw new IOException("Invalid AI smelting recipe cooking time");
					}
					if (smeltingRecipes.putIfAbsent(signature, new AiSmeltingRecipe(
							recipeKey, signature, output, outputCount, experience, cookingTime)) != null) {
						recipesNeedRewrite = true;
					}
				}
				case "workstation" -> {
					String workstation = encoded.get("workstation").getAsString();
					String process = encoded.get("process").getAsString();
					String discriminator = encoded.has("discriminator")
							? encoded.get("discriminator").getAsString() : "";
					JsonArray encodedIngredients = encoded.getAsJsonArray("ingredients");
					if (encodedIngredients == null || encodedIngredients.isEmpty()
							|| encodedIngredients.size() > WorkstationRecipeRequest.MAX_INGREDIENTS) {
						throw new IOException("Invalid AI workstation recipe ingredients");
					}
					List<WorkstationRecipeSignature.Ingredient> ingredients = new ArrayList<>();
					for (JsonElement ingredientElement : encodedIngredients) {
						JsonObject ingredient = ingredientElement.getAsJsonObject();
						ItemStack stack = ItemStack.OPTIONAL_CODEC.parse(ops, ingredient.get("stack"))
								.getOrThrow(IOException::new);
						ingredients.add(new WorkstationRecipeSignature.Ingredient(
								ingredient.get("slot").getAsString(), stack,
								ingredient.get("count").getAsInt(),
								WorkstationRecipeRequest.IngredientUse.valueOf(
										ingredient.get("use").getAsString().toUpperCase(java.util.Locale.ROOT))));
					}
					String visualDigest = format >= 6 ? encoded.get("visualReferenceDigest").getAsString() : null;
					WorkstationRecipeSignature signature = new WorkstationRecipeSignature(
							workstation, process, discriminator, ingredients, visualDigest);
					if (visualDigest != null && !visualDigest.equals(signature.visualReferenceDigest())) {
						recipesNeedRewrite = true;
					}
					if (rejected) {
						try {
							workstationRecipes.put(signature, AiWorkstationRecipe.rejected(signature,
									WorkstationRecipeRejection.fromJson(encoded.getAsJsonObject("rejection"))));
						} catch (RuntimeException invalid) {
							throw new IOException("Invalid AI workstation recipe rejection", invalid);
						}
					} else {
						JsonObject recipeData = encoded.get("recipeData") instanceof JsonObject data
								? data.deepCopy() : new JsonObject();
						DynamicContentDefinition workstationDefinition = DynamicContentCatalog.find(workstation);
						if (workstationDefinition != null && workstationDefinition.workstation() != null) {
							workstationDefinition.workstation().recipeDataSchema().validateValue(recipeData);
						}
						boolean alternate = encoded.has("alternate") && encoded.get("alternate").getAsBoolean();
						if (workstationRecipes.putIfAbsent(signature,
								new AiWorkstationRecipe(signature, output, outputCount, recipeData, alternate)) != null) {
							recipesNeedRewrite = true;
						}
					}
				}
				default -> throw new IOException("Unknown AI recipe type: " + type);
			}
		}
	}

	private ResourceKey<Recipe<?>> readSmeltingRecipeKey(JsonObject encoded, SmeltingRecipeSignature signature,
			String outputName) throws IOException {
		if (!encoded.has("id")) {
			recipesNeedRewrite = true;
			return legacySmeltingRecipeKey(signature, outputName);
		}
		try {
			Identifier id = Identifier.parse(encoded.get("id").getAsString());
			if (!LittleChemistry.MOD_ID.equals(id.getNamespace())
					|| !(id.getPath().startsWith("ai/smelting/") || id.getPath().startsWith("ai/smelting_"))) {
				throw new IOException("Invalid AI smelting recipe identifier");
			}
			ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, id);
			if (smeltingRecipes.values().stream().anyMatch(recipe -> recipe.recipeKey().equals(key))) {
				throw new IOException("Duplicate AI smelting recipe identifier");
			}
			return key;
		} catch (IllegalArgumentException | NullPointerException error) {
			throw new IOException("Invalid AI smelting recipe identifier", error);
		}
	}

	private RecipeDisplayId assignRecipeDisplay(RecipeSignature signature, AiCraftingRecipe recipe) {
		RecipeDisplayId existing = recipeDisplayIds.get(signature);
		if (existing != null) {
			recipesByDisplayId.put(existing, recipe);
			return existing;
		}
		RecipeDisplayId assigned = new RecipeDisplayId(nextRecipeDisplayId--);
		recipeDisplayIds.put(signature, assigned);
		recipesByDisplayId.put(assigned, recipe);
		return assigned;
	}

	private static ClientboundRecipeBookAddPacket.Entry recipeBookEntry(RecipeDisplayId id, AiCraftingRecipe recipe) {
		if (id == null) return null;
		RecipeDisplay display = recipe.display().stream().findFirst().orElse(null);
		if (display == null) return null;
		RecipeDisplayEntry contents = new RecipeDisplayEntry(
				id,
				display,
				OptionalInt.empty(),
				RecipeBookCategories.CRAFTING_MISC,
				Optional.of(recipe.placementInfo().ingredients())
		);
		return new ClientboundRecipeBookAddPacket.Entry(contents, false, false);
	}

	private static CraftingInput craftingInput(AbstractCraftingMenu menu, List<Slot> grid) {
		return CraftingInput.of(menu.getGridWidth(), menu.getGridHeight(), grid.stream().map(Slot::getItem).toList());
	}

	private static int biggestCraftableStack(RecipeSignature signature, Inventory inventory, List<Slot> grid,
			UUID excludedPortableId) {
		int result = Integer.MAX_VALUE;
		List<ItemStack> ingredients = signature.ingredients();
		for (int index = 0; index < ingredients.size(); index++) {
			ItemStack ingredient = ingredients.get(index);
			if (ingredient.isEmpty()) continue;
			boolean seen = false;
			for (int earlier = 0; earlier < index; earlier++) {
				if (RecipeSignature.matchesIngredient(ingredient, ingredients.get(earlier))) {
					seen = true;
					break;
				}
			}
			if (seen) continue;

			int usesPerCraft = 0;
			for (ItemStack candidate : ingredients) {
				if (RecipeSignature.matchesIngredient(ingredient, candidate)) usesPerCraft++;
			}
			int available = countMatching(inventory.getNonEquipmentItems(), ingredient, excludedPortableId)
					+ countMatching(grid.stream().map(Slot::getItem).toList(), ingredient, excludedPortableId);
			result = Math.min(result, available / usesPerCraft);
			result = Math.min(result, ingredient.getMaxStackSize());
		}
		return result == Integer.MAX_VALUE ? 0 : result;
	}

	private static int countMatching(List<ItemStack> stacks, ItemStack ingredient, UUID excludedPortableId) {
		int count = 0;
		for (ItemStack stack : stacks) {
			if (!isPortableCarrier(stack, excludedPortableId)
					&& RecipeSignature.matchesIngredient(ingredient, stack)) count += stack.getCount();
		}
		return count;
	}

	private static ItemStack takeMatching(Inventory inventory, ItemStack ingredient, int amount,
			UUID excludedPortableId) {
		ItemStack taken = ItemStack.EMPTY;
		int remaining = amount;
		for (int slot = 0; slot < inventory.getNonEquipmentItems().size() && remaining > 0; slot++) {
			ItemStack available = inventory.getItem(slot);
			if (isPortableCarrier(available, excludedPortableId)) continue;
			if (!RecipeSignature.matchesIngredient(ingredient, available)) continue;
			if (!taken.isEmpty() && !ItemStack.isSameItemSameComponents(taken, available)) continue;
			int count = Math.min(remaining, available.getCount());
			ItemStack removed = inventory.removeItem(slot, count);
			if (taken.isEmpty()) taken = removed;
			else taken.grow(removed.getCount());
			remaining -= removed.getCount();
		}
		if (remaining != 0) throw new IllegalStateException("Counted recipe ingredient disappeared during placement");
		return taken;
	}

	private static boolean isPortableCarrier(ItemStack stack, UUID tableId) {
		return tableId != null && tableId.equals(stack.get(PortableCraftingComponents.TABLE_ID));
	}

	private static void clearGridIntoInventory(Inventory inventory, List<Slot> grid) {
		for (Slot slot : grid) {
			ItemStack stack = slot.getItem().copy();
			if (!stack.isEmpty()) returnToMainInventory(inventory, stack);
			slot.set(ItemStack.EMPTY);
		}
		inventory.setChanged();
	}

	private static boolean canReturnGridToInventory(Inventory inventory, List<Slot> grid) {
		List<ItemStack> simulated = new ArrayList<>(
				inventory.getNonEquipmentItems().stream().map(ItemStack::copy).toList());
		for (Slot slot : grid) {
			ItemStack remaining = slot.getItem().copy();
			if (remaining.isEmpty()) continue;
			for (ItemStack target : simulated) {
				if (!remaining.isEmpty() && ItemStack.isSameItemSameComponents(target, remaining)
						&& target.getCount() < target.getMaxStackSize()) {
					int moved = Math.min(remaining.getCount(), target.getMaxStackSize() - target.getCount());
					target.grow(moved);
					remaining.shrink(moved);
				}
			}
			for (int index = 0; index < simulated.size() && !remaining.isEmpty(); index++) {
				if (!simulated.get(index).isEmpty()) continue;
				int moved = Math.min(remaining.getCount(), remaining.getMaxStackSize());
				simulated.set(index, remaining.copyWithCount(moved));
				remaining.shrink(moved);
			}
			if (!remaining.isEmpty()) return false;
		}
		return true;
	}

	private static void returnToMainInventory(Inventory inventory, ItemStack remaining) {
		for (ItemStack target : inventory.getNonEquipmentItems()) {
			if (!remaining.isEmpty() && ItemStack.isSameItemSameComponents(target, remaining)
					&& target.getCount() < target.getMaxStackSize()) {
				int moved = Math.min(remaining.getCount(), target.getMaxStackSize() - target.getCount());
				target.grow(moved);
				remaining.shrink(moved);
			}
		}
		for (int slot = 0; slot < inventory.getNonEquipmentItems().size() && !remaining.isEmpty(); slot++) {
			if (!inventory.getItem(slot).isEmpty()) continue;
			int moved = Math.min(remaining.getCount(), remaining.getMaxStackSize());
			inventory.setItem(slot, remaining.split(moved));
		}
		if (!remaining.isEmpty()) inventory.player.drop(remaining, false, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	private static NonNullList<ItemStack> portableItems(ItemStack carrier) {
		NonNullList<ItemStack> items = NonNullList.withSize(9, ItemStack.EMPTY);
		carrier.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(items);
		return items;
	}

	private boolean hasCraftingResult(List<ItemStack> items, ServerLevel level) {
		return !items.stream().allMatch(ItemStack::isEmpty)
				&& server.getRecipeManager().getRecipeFor(
						RecipeType.CRAFTING, CraftingInput.of(3, 3, items), level).isPresent();
	}

	/** Nanoseconds the last tables-file write took (station diagnostics). */
	public static long lastTablesFlushNanos;

	private void flushTables() throws IOException {
		if (!tablesDirty) return;
		long started = System.nanoTime();
		try {
			writeTables();
		} finally {
			lastTablesFlushNanos = System.nanoTime() - started;
		}
	}

	private void writeTables() throws IOException {
		JsonObject root = new JsonObject();
		root.addProperty("format", TABLES_FORMAT);
		JsonArray encodedTables = new JsonArray();
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		for (SharedCraftingContainer table : tables.values()) {
			if (table.isEmpty()) continue;
			JsonObject encoded = new JsonObject();
			encoded.addProperty("dimension", table.key().dimension().identifier().toString());
			encoded.addProperty("pos", table.key().packedPos());
			JsonArray items = new JsonArray();
			for (ItemStack stack : table.copyItems()) {
				items.add(ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).getOrThrow(IOException::new));
			}
			encoded.add("items", items);
			if (table.isRecipeReady()) encoded.addProperty("recipeReady", true);
			encodedTables.add(encoded);
		}
		root.add("tables", encodedTables);
		writeAtomically(tablesFile, root);
		tablesDirty = false;
	}

	private void saveRecipes(Map<RecipeSignature, AiCraftingRecipe> savedRecipes,
			Map<SmeltingRecipeSignature, AiSmeltingRecipe> savedSmeltingRecipes) throws IOException {
		saveRecipes(savedRecipes, savedSmeltingRecipes, workstationRecipes);
	}

	private void saveRecipes(Map<RecipeSignature, AiCraftingRecipe> savedRecipes,
			Map<SmeltingRecipeSignature, AiSmeltingRecipe> savedSmeltingRecipes,
			Map<WorkstationRecipeSignature, AiWorkstationRecipe> savedWorkstationRecipes) throws IOException {
		JsonObject root = new JsonObject();
		boolean existingResults = savedRecipes.values().stream()
				.anyMatch(recipe -> RecipeOutputs.isRegistryOutput(recipe.outputName()))
				|| savedSmeltingRecipes.values().stream()
				.anyMatch(recipe -> RecipeOutputs.isRegistryOutput(recipe.outputName()))
				|| savedWorkstationRecipes.values().stream()
				.anyMatch(recipe -> RecipeOutputs.isRegistryOutput(recipe.outputName()));
		// Worlds that never reuse a registered item keep the older format, so they still open in older versions.
		root.addProperty("format", existingResults ? RECIPES_FORMAT_EXISTING_RESULTS : RECIPES_FORMAT);
		JsonArray encodedRecipes = new JsonArray();
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		for (AiCraftingRecipe recipe : savedRecipes.values()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("type", "crafting");
			encoded.addProperty("width", recipe.signature().width());
			encoded.addProperty("height", recipe.signature().height());
			encoded.addProperty("visualReferenceDigest", recipe.signature().visualReferenceDigest());
			JsonArray ingredients = new JsonArray();
			for (ItemStack ingredient : recipe.signature().ingredients()) {
				ingredients.add(ItemStack.OPTIONAL_CODEC.encodeStart(ops, ingredient).getOrThrow(IOException::new));
			}
			encoded.add("ingredients", ingredients);
			JsonArray ingredientUses = new JsonArray();
			for (CraftingIngredientUse use : recipe.ingredientUses()) {
				ingredientUses.add(use.serializedName());
			}
			encoded.add("ingredientUses", ingredientUses);
			encoded.addProperty("output", recipe.outputName());
			encoded.addProperty("outputCount", recipe.outputCount());
			if (recipe.station() != null) encoded.addProperty("station", recipe.station());
			encodedRecipes.add(encoded);
		}
		for (AiSmeltingRecipe recipe : savedSmeltingRecipes.values()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("type", "smelting");
			encoded.addProperty("id", recipe.recipeKey().identifier().toString());
			encoded.addProperty("visualReferenceDigest", recipe.signature().visualReferenceDigest());
			encoded.add("ingredient", ItemStack.OPTIONAL_CODEC.encodeStart(ops, recipe.signature().ingredient())
					.getOrThrow(IOException::new));
			encoded.addProperty("output", recipe.outputName());
			encoded.addProperty("outputCount", recipe.outputCount());
			encoded.addProperty("experience", recipe.experience());
			encoded.addProperty("cookingTime", recipe.cookingTime());
			encodedRecipes.add(encoded);
		}
		for (AiWorkstationRecipe recipe : savedWorkstationRecipes.values()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("type", "workstation");
			encoded.addProperty("workstation", recipe.signature().workstationName());
			encoded.addProperty("process", recipe.signature().processId());
			encoded.addProperty("visualReferenceDigest", recipe.signature().visualReferenceDigest());
			if (!recipe.signature().discriminator().isEmpty()) {
				encoded.addProperty("discriminator", recipe.signature().discriminator());
			}
			JsonArray ingredients = new JsonArray();
			for (WorkstationRecipeSignature.Ingredient ingredient : recipe.signature().ingredients()) {
				JsonObject value = new JsonObject();
				value.addProperty("slot", ingredient.slotId());
				value.add("stack", ItemStack.OPTIONAL_CODEC.encodeStart(ops, ingredient.stack())
						.getOrThrow(IOException::new));
				value.addProperty("count", ingredient.count());
				value.addProperty("use", ingredient.use().name().toLowerCase(java.util.Locale.ROOT));
				ingredients.add(value);
			}
			encoded.add("ingredients", ingredients);
			if (recipe.isRejected()) {
				encoded.add("rejection", recipe.rejection().toJson());
			} else {
				encoded.addProperty("output", recipe.outputName());
				encoded.addProperty("outputCount", recipe.outputCount());
				encoded.add("recipeData", recipe.recipeData());
				if (recipe.isAlternate()) encoded.addProperty("alternate", true);
			}
			encodedRecipes.add(encoded);
		}
		root.add("recipes", encodedRecipes);
		writeAtomically(recipesFile, root);
		com.yeyito.littlechemistry.viewer.RecipeViewerServer.markDirty();
	}

	static JsonObject parseObject(Path path) throws IOException {
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(path));
			if (parsed instanceof JsonObject object) return object;
			throw new IOException("Expected a JSON object in " + path.getFileName());
		} catch (RuntimeException error) {
			throw new IOException("Could not parse " + path.getFileName(), error);
		}
	}

	static int requireFormat(JsonObject root, int minimum, int maximum) throws IOException {
		if (!root.has("format")) {
			throw new IOException("Unsupported Little Chemistry crafting data format");
		}
		int format = root.get("format").getAsInt();
		if (format < minimum || format > maximum) {
			throw new IOException("Unsupported Little Chemistry crafting data format");
		}
		return format;
	}

	static void writeAtomically(Path destination, JsonObject root) throws IOException {
		Files.createDirectories(destination.getParent());
		Path temporary = destination.resolveSibling(destination.getFileName() + ".tmp");
		Files.writeString(temporary, root.toString());
		try {
			Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
			Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	static Component error(String message) {
		return Component.literal("[Little Chemistry] " + message).withStyle(ChatFormatting.RED);
	}

	static String safeMessage(Throwable throwable) {
		Throwable current = throwable;
		while (current.getCause() != null) current = current.getCause();
		String message = current.getMessage();
		if (message == null || message.isBlank()) return current.getClass().getSimpleName();
		String safe = message.replaceAll("[\\r\\n]+", " ").trim();
		return safe.length() <= 500 ? safe : safe.substring(0, 500) + "…";
	}

	// Journaled jobs (GenerationJob): a server stop suspends them, the next start carries them on, and a periodic sweep
	// makes sure no table, furnace, or workstation stays locked without a running job behind it.

	private static final int LOCK_SWEEP_INTERVAL_TICKS = 200;
	private static final int TABLE_FLUSH_INTERVAL_TICKS = 40;

	/** Suspends a journaled job for the next start, or cancels one that is not journaled; true when suspended. */
	private static boolean suspendOrCancel(GenerationJob journal, CompletableFuture<?> promise, Future<?> task) {
		if (journal != null) journal.suspend();
		if (journal != null && journal.suspended()) return true;
		promise.completeExceptionally(new IllegalStateException("Server stopped during recipe generation"));
		if (task != null) task.cancel(true);
		return false;
	}

	/** Journals a new recipe job; null when the journal cannot be written (the job then runs, but not across a stop). */
	GenerationJob journal(String kind, JsonObject context, String policy, JsonObject schema, JsonObject lock,
			Set<UUID> requesters) {
		JsonObject request = new JsonObject();
		request.add("context", context.deepCopy());
		if (policy != null) {
			request.addProperty("policy", policy);
			request.add("schema", schema.deepCopy());
		}
		try {
			return GenerationJob.create(GenerationJob.directory(server), kind, request, lock, requesters);
		} catch (IOException | RuntimeException error) {
			LittleChemistry.LOGGER.warn("Could not journal a {} recipe job; it will not survive a restart", kind, error);
			return null;
		}
	}

	static void journalJoin(GenerationJob journal, JsonObject lock, UUID requester) {
		if (journal == null) return;
		journal.lock(lock);
		journal.addRequester(requester);
	}

	static void finishJournal(GenerationJob journal) {
		if (journal != null) journal.finish();
	}

	com.mojang.serialization.DynamicOps<JsonElement> jsonOps() {
		return server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
	}

	private JsonObject craftingLock(ActiveJob job) {
		JsonObject lock = new JsonObject();
		lock.add("signature", RecipeJobCodec.crafting(jsonOps(), job.signature));
		JsonArray places = new JsonArray();
		for (SharedCraftingContainer table : job.tables) {
			places.add(table.isPortable() ? RecipeJobCodec.portable(table.portableId())
					: RecipeJobCodec.place(table.key().dimension(), table.key().packedPos()));
		}
		for (Map.Entry<UUID, ActiveJob> waiting : resumedPortableJobs.entrySet()) {
			if (waiting.getValue() == job) places.add(RecipeJobCodec.portable(waiting.getKey()));
		}
		lock.add("tables", places);
		if (job.station != null) lock.addProperty("station", job.station);
		return lock;
	}

	private JsonObject smeltingLock(ActiveSmeltingJob job) {
		JsonObject lock = new JsonObject();
		lock.add("signature", RecipeJobCodec.smelting(jsonOps(), job.signature));
		JsonArray places = new JsonArray();
		for (Container furnace : job.furnaces) {
			if (furnace instanceof FurnaceBlockEntity entity && entity.getLevel() != null) {
				places.add(RecipeJobCodec.place(entity.getLevel().dimension(), entity.getBlockPos().asLong()));
			}
		}
		for (Map.Entry<TableKey, ActiveSmeltingJob> waiting : resumedFurnaceJobs.entrySet()) {
			if (waiting.getValue() == job) {
				places.add(RecipeJobCodec.place(waiting.getKey().dimension(), waiting.getKey().packedPos()));
			}
		}
		lock.add("furnaces", places);
		return lock;
	}

	private JsonObject workstationLock(ActiveWorkstationJob job) {
		JsonObject lock = new JsonObject();
		lock.add("signature", RecipeJobCodec.workstation(jsonOps(), job.signature));
		JsonArray places = new JsonArray();
		for (WorkstationKey key : job.workstations) places.add(RecipeJobCodec.place(key.dimension(), key.packedPos()));
		lock.add("workstations", places);
		return lock;
	}

	/**
	 * Carries on the recipe jobs an earlier server process journaled; called once at start, after the content catalog
	 * loaded. Each gets its locks back and continues its conversation (or starts over on the same request when the
	 * conversation is gone). A job that can no longer run (its ingredient or workstation was deleted) is dropped and
	 * its requesters are told. Returns the kinds it did not handle.
	 */
	public List<GenerationJob> resumeJournaledJobs(List<GenerationJob> journaled) {
		List<GenerationJob> others = new ArrayList<>();
		for (GenerationJob journal : journaled) {
			try {
				switch (journal.kind()) {
					case "crafting" -> resumeCrafting(journal);
					case "smelting" -> resumeSmelting(journal);
					case "workstation" -> resumeWorkstation(journal);
					case "station" -> stations.resume(journal);
					default -> others.add(journal);
				}
			} catch (RuntimeException unreadable) {
				LittleChemistry.LOGGER.error("Could not resume {}; dropping it", journal, unreadable);
				com.yeyito.littlechemistry.ai.generation.GenerationJobs.giveUp(server, journal, error(
						"A recipe the AI was inventing before the server restarted could not be carried on: "
								+ safeMessage(unreadable)));
			}
		}
		return others;
	}

	private void resumeCrafting(GenerationJob journal) {
		JsonObject lock = journal.lock();
		RecipeSignature signature = RecipeJobCodec.crafting(jsonOps(), lock.getAsJsonObject("signature"));
		if (signature.referencesUnavailableDynamicContent()) {
			com.yeyito.littlechemistry.ai.generation.GenerationJobs.giveUp(server, journal, error(
					"A crafting ingredient was deleted, so the recipe the AI was inventing before the restart was dropped."));
			return;
		}
		CraftingInput input = CraftingInput.of(signature.width(), signature.height(), signature.ingredients());
		if (jobs.containsKey(signature) || jobs.containsKey(signature.mirrored())
				|| server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, server.overworld()).isPresent()) {
			LittleChemistry.LOGGER.info("{} already has its recipe; nothing to resume", journal);
			journal.finish();
			return;
		}
		ActiveJob job = new ActiveJob(signature);
		job.journal = journal.adopt();
		job.requesters.addAll(journal.requesters());
		job.station = lock.has("station") ? lock.get("station").getAsString() : null;
		for (JsonElement element : lock.getAsJsonArray("tables")) {
			JsonObject place = element.getAsJsonObject();
			if (place.has("portable")) {
				resumedPortableJobs.put(UUID.fromString(place.get("portable").getAsString()), job);
				continue;
			}
			ServerLevel level = server.getLevel(RecipeJobCodec.dimension(place));
			if (level == null) continue;
			SharedCraftingContainer table = table(level, BlockPos.of(RecipeJobCodec.pos(place)));
			RecipeSignature current = RecipeSignature.capture(table);
			if (!table.isLocked() && current != null
					&& (current.equals(signature) || current.mirrored().equals(signature))) {
				table.lock(signature);
				job.tables.add(table);
			}
		}
		jobs.put(signature, job);
		JsonObject context = journal.request().getAsJsonObject("context");
		job.task = submitGeneration(job.promise, context, null, null, job.requesters, job.journal);
		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				discardPendingSource(generated);
				return;
			}
			server.execute(() -> complete(job, generated, failure));
		});
		announceResumed(journal, job.requesters, () -> jobs.get(signature) == job);
	}

	private void resumeSmelting(GenerationJob journal) {
		JsonObject lock = journal.lock();
		SmeltingRecipeSignature signature = RecipeJobCodec.smelting(jsonOps(), lock.getAsJsonObject("signature"));
		if (signature.referencesUnavailableDynamicContent()) {
			com.yeyito.littlechemistry.ai.generation.GenerationJobs.giveUp(server, journal, error(
					"The smelting ingredient was deleted, so the recipe the AI was inventing before the restart was dropped."));
			return;
		}
		if (smeltingJobs.containsKey(signature) || server.getRecipeManager().getRecipeFor(RecipeType.SMELTING,
				new SingleRecipeInput(signature.ingredient()), server.overworld()).isPresent()) {
			LittleChemistry.LOGGER.info("{} already has its recipe; nothing to resume", journal);
			journal.finish();
			return;
		}
		ActiveSmeltingJob job = new ActiveSmeltingJob(signature);
		job.journal = journal.adopt();
		job.requesters.addAll(journal.requesters());
		for (JsonElement element : lock.getAsJsonArray("furnaces")) {
			JsonObject place = element.getAsJsonObject();
			resumedFurnaceJobs.put(new TableKey(RecipeJobCodec.dimension(place), RecipeJobCodec.pos(place)), job);
		}
		smeltingJobs.put(signature, job);
		JsonObject context = journal.request().getAsJsonObject("context");
		job.task = submitGeneration(job.promise, context, null, null, job.requesters, job.journal);
		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				discardPendingSource(generated);
				return;
			}
			server.execute(() -> completeSmelting(job, generated, failure));
		});
		announceResumed(journal, job.requesters, () -> smeltingJobs.get(signature) == job);
	}

	private void resumeWorkstation(GenerationJob journal) {
		JsonObject lock = journal.lock();
		WorkstationRecipeSignature signature = RecipeJobCodec.workstation(jsonOps(), lock.getAsJsonObject("signature"));
		DynamicContentDefinition definition = DynamicContentCatalog.find(signature.workstationName());
		if (definition == null || definition.workstation() == null || signature.referencesUnavailableDynamicContent()) {
			com.yeyito.littlechemistry.ai.generation.GenerationJobs.giveUp(server, journal, error(
					"The workstation or one of its ingredients was deleted, so the recipe the AI was inventing before "
							+ "the restart was dropped."));
			return;
		}
		if (findWorkstationRecipe(signature) != null || findWorkstationJob(signature) != null) {
			LittleChemistry.LOGGER.info("{} already has its recipe; nothing to resume", journal);
			journal.finish();
			return;
		}
		ActiveWorkstationJob job = new ActiveWorkstationJob(signature);
		for (JsonElement element : lock.getAsJsonArray("workstations")) {
			JsonObject place = element.getAsJsonObject();
			WorkstationKey key = new WorkstationKey(RecipeJobCodec.dimension(place), RecipeJobCodec.pos(place));
			if (workstationJobs.putIfAbsent(key, job) == null) job.workstations.add(key);
		}
		if (job.workstations.isEmpty()) {
			LittleChemistry.LOGGER.warn("{} has no workstation left to lock; dropping it", journal);
			journal.finish();
			return;
		}
		job.journal = journal.adopt();
		job.requesters.addAll(journal.requesters());
		JsonObject request = journal.request();
		job.task = submitGeneration(job.promise, request.getAsJsonObject("context"),
				request.get("policy").getAsString(), request.getAsJsonObject("schema"), job.requesters, job.journal);
		job.promise.whenComplete((generated, failure) -> {
			if (!server.isRunning()) {
				discardPendingSource(generated);
				return;
			}
			server.execute(() -> completeWorkstation(job, generated, failure));
		});
		announceResumed(journal, job.requesters, () -> isWorkstationJobActive(job));
	}

	void announceResumed(GenerationJob journal, Set<UUID> requesters, java.util.function.BooleanSupplier stillRunning) {
		LittleChemistry.LOGGER.info("Resumed {} for {} requester(s)", journal, requesters.size());
		com.yeyito.littlechemistry.ai.generation.GenerationJobs.tell(server, requesters,
				Component.literal("[Little Chemistry] The server restarted; the AI is still inventing your recipes.")
						.withStyle(ChatFormatting.GRAY), stillRunning);
	}

	/** Locks a portable table again for the job that resumed while its carrier was out of sight. */
	private void relockResumedPortable(UUID tableId, SharedCraftingContainer table) {
		if (resumedPortableJobs.isEmpty()) return;
		ActiveJob job = resumedPortableJobs.remove(tableId);
		if (job == null || jobs.get(job.signature) != job || table.isLocked()) return;
		RecipeSignature current = RecipeSignature.capture(table);
		if (current == null || !(current.equals(job.signature) || current.mirrored().equals(job.signature))) return;
		table.lock(job.signature);
		job.tables.add(table);
	}

	/** Locks a furnace again for the smelting job that resumed while its block entity was not loaded. */
	private boolean relockResumedFurnace(Container furnace) {
		if (!(furnace instanceof FurnaceBlockEntity entity) || !(entity.getLevel() instanceof ServerLevel level)) {
			return false;
		}
		ActiveSmeltingJob job = resumedFurnaceJobs.remove(TableKey.of(level, entity.getBlockPos()));
		if (job == null || smeltingJobs.get(job.signature) != job) return false;
		if (!job.signature.equals(SmeltingRecipeSignature.fromStack(furnace.getItem(0)))) return false;
		furnaceLocks.put(furnace, job.signature);
		job.furnaces.add(furnace);
		return true;
	}

	/**
	 * Every lock must end unlocked or resumed: releases table and furnace locks no registered job holds, and completes a
	 * job whose result arrived but whose completion never ran (it would keep its table on "Making Recipe" forever).
	 */
	void sweepOrphanLocks() {
		for (ActiveJob job : List.copyOf(jobs.values())) {
			if (RecipeJobSweep.stale(job.promise, job.journal, () -> ++job.doneSweeps, () -> job.doneSweeps = 0)) {
				LittleChemistry.LOGGER.warn("Completing a crafting recipe job whose completion never ran");
				complete(job, RecipeJobSweep.resultOf(job.promise), RecipeJobSweep.failureOf(job.promise));
			}
		}
		for (ActiveSmeltingJob job : List.copyOf(smeltingJobs.values())) {
			if (RecipeJobSweep.stale(job.promise, job.journal, () -> ++job.doneSweeps, () -> job.doneSweeps = 0)) {
				LittleChemistry.LOGGER.warn("Completing a smelting recipe job whose completion never ran");
				completeSmelting(job, RecipeJobSweep.resultOf(job.promise), RecipeJobSweep.failureOf(job.promise));
			}
		}
		for (ActiveWorkstationJob job : new HashSet<>(workstationJobs.values())) {
			if (RecipeJobSweep.stale(job.promise, job.journal, () -> ++job.doneSweeps, () -> job.doneSweeps = 0)) {
				LittleChemistry.LOGGER.warn("Completing a workstation recipe job whose completion never ran");
				completeWorkstation(job, RecipeJobSweep.resultOf(job.promise), RecipeJobSweep.failureOf(job.promise));
			}
		}
		List<SharedCraftingContainer> locked = new ArrayList<>();
		for (SharedCraftingContainer table : tables.values()) if (table.isLocked()) locked.add(table);
		for (SharedCraftingContainer table : portableTables.values()) if (table.isLocked()) locked.add(table);
		for (SharedCraftingContainer table : locked) {
			RecipeSignature held = table.lockSignature();
			ActiveJob job = held == null ? null : jobs.get(held);
			if (job != null && job.tables.contains(table)) continue;
			if (CraftJudgeFlow.heldForJudge(table)) continue;
			LittleChemistry.LOGGER.warn("Unlocking a crafting grid locked for a recipe job that no longer exists");
			table.unlock(held);
		}
		furnaceLocks.entrySet().removeIf(entry -> {
			ActiveSmeltingJob job = smeltingJobs.get(entry.getValue());
			return job == null || !job.furnaces.contains(entry.getKey());
		});
		stations.sweep();
	}

	public record TableKey(ResourceKey<Level> dimension, long packedPos) {
		static TableKey of(ServerLevel level, BlockPos pos) {
			return new TableKey(level.dimension(), pos.asLong());
		}
	}

	private record WorkstationKey(ResourceKey<Level> dimension, long packedPos) {
		private static WorkstationKey of(ServerLevel level, BlockPos pos) {
			return new WorkstationKey(level.dimension(), pos.asLong());
		}
	}

	private final class ActiveJob {
		private final RecipeSignature signature;
		private final Set<SharedCraftingContainer> tables = new HashSet<>();
		private final Set<UUID> requesters = new HashSet<>();
		private final CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise = new CompletableFuture<>();
		private Future<?> task;
		private GenerationJob journal;
		private int doneSweeps;
		private String station;
		private com.yeyito.littlechemistry.crafting.judge.JudgeRequest judgeRequest;
		private com.yeyito.littlechemistry.crafting.judge.Judgement judgement;

		private ActiveJob(RecipeSignature signature) {
			this.signature = signature;
		}
	}

	private final class ActiveSmeltingJob {
		private final SmeltingRecipeSignature signature;
		private final Set<Container> furnaces = Collections.newSetFromMap(new IdentityHashMap<>());
		private final Set<UUID> requesters = new HashSet<>();
		private final CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise = new CompletableFuture<>();
		private Future<?> task;
		private GenerationJob journal;
		private int doneSweeps;

		private ActiveSmeltingJob(SmeltingRecipeSignature signature) {
			this.signature = signature;
		}
	}

	private final class ActiveWorkstationJob {
		private final WorkstationRecipeSignature signature;
		private final Set<String> lockedSlotIds;
		private final Set<WorkstationKey> workstations = new HashSet<>();
		private final Set<UUID> requesters = new HashSet<>();
		private final CompletableFuture<RecipeGenerationAgent.GeneratedRecipe> promise = new CompletableFuture<>();
		private Future<?> task;
		private GenerationJob journal;
		private int doneSweeps;
		private String goal;

		private ActiveWorkstationJob(WorkstationRecipeSignature signature) {
			this.signature = signature;
			Set<String> lockedSlotIds = new HashSet<>();
			for (WorkstationRecipeSignature.Ingredient ingredient : signature.ingredients()) {
				lockedSlotIds.add(ingredient.slotId());
			}
			this.lockedSlotIds = Set.copyOf(lockedSlotIds);
		}
	}
}
