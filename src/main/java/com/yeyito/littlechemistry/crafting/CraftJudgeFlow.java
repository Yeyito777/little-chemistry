package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.LittleChemistryHost;
import com.yeyito.littlechemistry.ai.generation.CraftRequestSection;
import com.yeyito.littlechemistry.ai.judge.CraftJudging;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.crafting.judge.GoalSeed;
import com.yeyito.littlechemistry.crafting.judge.JudgeHooks;
import com.yeyito.littlechemistry.crafting.judge.JudgeItems;
import com.yeyito.littlechemistry.crafting.judge.JudgeNetworking;
import com.yeyito.littlechemistry.crafting.judge.JudgeProfile;
import com.yeyito.littlechemistry.crafting.judge.JudgeRequest;
import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import com.yeyito.littlechemistry.crafting.judge.Judgement;
import com.yeyito.littlechemistry.crafting.judge.RefusalDisplay;
import com.yeyito.littlechemistry.crafting.judge.Requirement;
import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Little Chemistry's crafting requests: every Make Recipe (crafting tables, the 2x2 inventory grid, generated
 * workstations) asks the runtime's judge first with LC's strict, realistic policy. A grant installs the recipe at once,
 * a build starts the normal job briefed by the judge, a refusal shows on the result slot with what is missing (each
 * missing new thing becomes a goal). {@code -Dlittlechemistry.judge=false} turns judging off.
 */
public final class CraftJudgeFlow {
	public static final String HANDS = JudgeRequest.HANDS;
	public static final String TABLE = "minecraft:crafting_table";
	public static final String STICK = Engine.NAMESPACE + ":crafting_table_on_a_stick";
	public static final TagKey<Item> HAND_TOOLS = TagKey.create(Registries.ITEM, Engine.id("hand_tools"));
	private static final ThreadLocal<Boolean> IN_HANDS = ThreadLocal.withInitial(() -> false);
	private static final Map<CraftingContainer, Refusal> REFUSALS = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Set<UUID> JUDGING_HANDS = Collections.synchronizedSet(new java.util.HashSet<>());
	/** Tables locked while the judge answers (no job holds them yet): the lock sweep must leave them locked. */
	private static final Set<Object> JUDGING_TABLES = Collections.synchronizedSet(
			Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
	private static final List<PreCheck> PRE_CHECKS = new java.util.concurrent.CopyOnWriteArrayList<>();
	private static boolean initialized;

	/**
	 * A deterministic rule checked before the judge on crafting grids (tables and the 2x2 grid): a sentence refuses the
	 * craft at once with no AI call (e.g. a vanilla pattern missing its tool). Null or empty: no objection.
	 */
	@FunctionalInterface
	public interface PreCheck {
		@Nullable String check(ServerLevel level, net.minecraft.world.item.crafting.CraftingInput grid);
	}

	public static void preCheck(PreCheck check) {
		PRE_CHECKS.add(check);
	}

	/** The first pre-check objection for this grid, or null. */
	static @Nullable String objection(ServerLevel level, CraftingContainer grid) {
		for (PreCheck check : PRE_CHECKS) {
			try {
				String sentence = check.check(level, grid.asCraftInput());
				if (sentence != null && !sentence.isBlank()) return sentence;
			} catch (RuntimeException failure) {
				LittleChemistry.LOGGER.warn("A crafting pre-check failed", failure);
			}
		}
		return null;
	}

	/** Refuses a grid by a pre-check sentence (no judge, nothing stored). */
	private static boolean refuseByRule(ServerPlayer player, int containerId, CraftingContainer grid,
			RecipeSignature signature, String sentence) {
		Judgement refusal = Judgement.refuse(sentence, List.of());
		REFUSALS.put(grid, new Refusal(signature, RefusalDisplay.stack(refusal)));
		JudgeNetworking.sendView(player, containerId, JudgeView.of(JudgeNetworking.request(player, containerId), refusal));
		echo(player, containerId, chat(refusal));
		return true;
	}

	private CraftJudgeFlow() {
	}

	private record Refusal(RecipeSignature signature, ItemStack display) {
	}

	public static synchronized void initialize() {
		if (initialized) return;
		initialized = true;
		CraftJudging.enable(LittleChemistryHost.host(), profile());
		ServerLifecycleEvents.SERVER_STARTED.register(CraftJudgeFlow::seedGoals);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) seedGoals(server);
		});
		CraftJudgeCommands.register();
		com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishes.initialize();
	}

	/** LC's judge: the policy in {@code little_chemistry/judge/policy.md}, Opus at low effort unless overridden. */
	static JudgeProfile profile() {
		String policy;
		try (InputStream in = CraftJudgeFlow.class.getResourceAsStream("/little_chemistry/judge/policy.md")) {
			policy = in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException unreadable) {
			policy = null;
		}
		if (policy == null) LittleChemistry.LOGGER.error("The judge policy is missing from the jar; using the engine's");
		return JudgeProfile.of(policy).withModel(System.getProperty("littlechemistry.judgeModel"),
				System.getProperty("littlechemistry.judgeEffort"));
	}

	public static boolean enabled() {
		return !"false".equalsIgnoreCase(System.getProperty("littlechemistry.judge"));
	}

	// --- the 2x2 grid and station-scoped recipes ---

	/** Whether the crafting grid being matched right now is the 2x2 inventory grid (bare hands). */
	static boolean inHands() {
		return IN_HANDS.get();
	}

	/** Brackets a recipe lookup for a crafting menu's grid (hands when the menu is the player's inventory). */
	public static void enterGrid(boolean hands) {
		IN_HANDS.set(hands);
	}

	public static void exitGrid() {
		IN_HANDS.set(false);
	}

	/** The refusal barrier to show for this grid's current contents, or empty. */
	public static ItemStack refusal(CraftingContainer grid) {
		Refusal refusal = REFUSALS.get(grid);
		if (refusal == null) return ItemStack.EMPTY;
		RecipeSignature current = RecipeSignature.capture(grid);
		if (current == null || !(current.equals(refusal.signature()) || current.mirrored().equals(refusal.signature()))) {
			REFUSALS.remove(grid);
			return ItemStack.EMPTY;
		}
		return refusal.display().copy();
	}

	/** The 2x2 grid's Make Recipe state for a player (server side). */
	public static int handsState(ServerPlayer player, InventoryMenu menu, ItemStack result) {
		CraftingContainer grid = menu.getCraftSlots();
		if (grid.isEmpty()) return AiRecipeMenuAccess.EMPTY_OR_VALID;
		if (JUDGING_HANDS.contains(player.getUUID())) return AiRecipeMenuAccess.GENERATING;
		if (!result.isEmpty() && !WorkstationRecipeRejection.isDisplayStack(result)) return AiRecipeMenuAccess.EMPTY_OR_VALID;
		AiCraftingManager manager = AiCraftingManager.active();
		RecipeSignature signature = RecipeSignature.capture(grid);
		if (manager != null && signature != null && manager.craftingJobRunning(signature)) return AiRecipeMenuAccess.GENERATING;
		return AiRecipeMenuAccess.MAKE_RECIPE_AVAILABLE;
	}

	/** Make Recipe in the 2x2 inventory grid: judged at {@code hands}; inputs are never locked. */
	public static boolean requestHands(ServerPlayer player, InventoryMenu menu) {
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null || !enabled()) return false;
		CraftingContainer grid = menu.getCraftSlots();
		RecipeSignature signature = RecipeSignature.capture(grid);
		if (signature == null) {
			if (adviseHands(player)) return true;
			player.sendSystemMessage(AiCraftingManager.error("Put ingredients in the crafting grid first."));
			return false;
		}
		ServerLevel level = player.level();
		enterGrid(true);
		boolean hasRecipe;
		try {
			hasRecipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level)
					.isPresent();
		} finally {
			exitGrid();
		}
		if (hasRecipe) {
			player.sendSystemMessage(AiCraftingManager.error("That crafting grid already has a valid recipe."));
			return false;
		}
		if (manager.joinCraftingJob(player, signature)) return true;
		String objection = objection(level, grid);
		if (objection != null) {
			refuseByRule(player, menu.containerId, grid, signature, objection);
			refreshHands(player);
			return true;
		}
		if (!JUDGING_HANDS.add(player.getUUID())) return false;
		if (manager.craftingBusy()) {
			JUDGING_HANDS.remove(player.getUUID());
			player.sendSystemMessage(AiCraftingManager.error("The AI is busy inventing other recipes. Try again shortly."));
			return false;
		}
		REFUSALS.remove(grid);
		JudgeRequest request = request(player, HANDS, "Bare hands (2x2 inventory grid)",
				"No tools or heat but hand tools placed in the grid.", signature.ingredients(), signature.width(), null,
				null, null);
		int containerId = menu.containerId;
		JudgeNetworking.sendView(player, containerId, JudgeView.judging(request.request()));
		CraftJudging.judge(level.getServer(), request).whenComplete((outcome, failure) -> {
			JUDGING_HANDS.remove(player.getUUID());
			if (failure != null) {
				failed(player, containerId, request, failure);
				return;
			}
			Judgement judgement = outcome.judgement();
			show(player, containerId, request, judgement);
			switch (judgement.verdict()) {
				case GRANT -> grant(manager, player, signature, judgement, HANDS);
				case BUILD -> {
					if (claimGoal(player, judgement)) {
						manager.startCraftingJob(player, null, signature, section(player, request, judgement), HANDS, request,
								judgement);
					}
				}
				case REFUSE -> REFUSALS.put(grid, new Refusal(signature, RefusalDisplay.stack(judgement)));
			}
			refreshHands(player);
		});
		return true;
	}

	/** Recomputes the 2x2 result of these players (a recipe for their grid may have appeared). */
	static void refreshHands(MinecraftServer server, Set<UUID> players) {
		for (UUID id : players) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) refreshHands(player);
		}
	}

	private static void refreshHands(ServerPlayer player) {
		InventoryMenu menu = player.inventoryMenu;
		menu.slotsChanged(menu.getCraftSlots());
		menu.broadcastChanges();
	}

	/**
	 * A made goal's exact produce shows live: when this grid (no recipe yet) holds a made goal's inputs at its station
	 * or with the goal tool, the grant is installed as a recipe right away (no AI). True when one was installed.
	 */
	public static boolean installLiveProduce(AbstractContainerMenu menu, ServerLevel level, CraftingContainer grid) {
		if (!enabled() || grid.isEmpty() || AiCraftingManager.active() == null) return false;
		String station = menu instanceof InventoryMenu ? HANDS : stationKey(level, grid);
		List<ItemStack> inputs = grid.getItems().stream().filter(stack -> !stack.isEmpty()).toList();
		Judgement grant = CraftJudging.produce(level.getServer(), station, inputs);
		if (grant == null) return false;
		RecipeSignature signature = RecipeSignature.capture(grid);
		if (signature == null) return false;
		try {
			AiCraftingManager.active().installGrantedRecipe(signature, grant.item(), grant.count(), station);
			return true;
		} catch (IOException | RuntimeException refused) {
			LittleChemistry.LOGGER.debug("Live produce not installed: {}", refused.toString());
			return false;
		}
	}

	private static String stationKey(ServerLevel level, CraftingContainer grid) {
		if (!(grid instanceof SharedCraftingContainer table)) return TABLE;
		if (table.isPortable()) return STICK;
		ServerLevel at = level.getServer().getLevel(table.key().dimension());
		return at == null ? TABLE : BuiltInRegistries.BLOCK.getKey(at.getBlockState(BlockPos.of(table.key().packedPos())).getBlock()).toString();
	}

	private record TableStation(String key, String name, String about, @Nullable ServerLevel level, @Nullable BlockPos pos) {
	}

	private static TableStation tableStation(ServerPlayer player, SharedCraftingContainer table) {
		if (table.isPortable()) {
			return new TableStation(STICK, "Crafting Table on a Stick", "A portable workbench with basic hand tools; no heat.",
					null, null);
		}
		ServerLevel level = player.level().getServer().getLevel(table.key().dimension());
		BlockPos pos = BlockPos.of(table.key().packedPos());
		String about = "A workbench with basic hand tools (saw, hammer, chisel); no heat, no machines.";
		if (level == null) return new TableStation(TABLE, "Crafting Table", about, null, pos);
		return new TableStation(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString(),
				level.getBlockState(pos).getBlock().getName().getString(), about, level, pos);
	}

	// --- empty grid: "what do I need for this?" ---

	/** Make Recipe (or Enter) on an empty table with a request: the judge says what it takes. False: no request. */
	static boolean adviseTable(ServerPlayer player, SharedCraftingContainer table) {
		TableStation at = tableStation(player, table);
		return advise(player, at.key(), at.name(), at.about(), at.level(), at.pos(), 3);
	}

	/** The same on an empty 2x2 inventory grid. */
	static boolean adviseHands(ServerPlayer player) {
		return advise(player, HANDS, "Bare hands (2x2 inventory grid)", "No tools or heat but hand tools placed in the grid.",
				null, null, 2);
	}

	/** The same on an AI workstation whose recipe inputs are all empty. */
	static boolean adviseWorkstation(ServerPlayer player, DynamicBlockEntity workstation, DynamicContentDefinition definition) {
		if (definition == null || definition.workstation() == null) return false;
		for (var slot : definition.workstation().slots()) {
			if (slot.role().capturesRecipeInput() && !workstation.stack(slot.id()).isEmpty()) return false;
		}
		return advise(player, Engine.NAMESPACE + ":" + definition.name(), definition.displayName(), definition.description(),
				(ServerLevel) workstation.getLevel(), workstation.getBlockPos(), 0);
	}

	private static boolean advise(ServerPlayer player, String station, String name, String about,
			@Nullable ServerLevel level, @Nullable BlockPos pos, int width) {
		if (!enabled()) return false;
		int containerId = player.containerMenu.containerId;
		if (JudgeNetworking.request(player, containerId).isBlank()) return false;
		JsonObject extra = new JsonObject();
		extra.addProperty("emptyGrid", true);
		JudgeRequest request = request(player, station, name, about, List.of(), width, null, level, pos).withExtra(extra);
		JudgeNetworking.sendView(player, containerId, JudgeView.judging(request.request()));
		CraftJudging.judge(player.level().getServer(), request).whenComplete((outcome, failure) -> {
			if (failure != null) {
				failed(player, containerId, request, failure);
				return;
			}
			show(player, containerId, request, advice(outcome.judgement()));
		});
		return true;
	}

	/** An empty grid never crafts: whatever the judge said becomes "what it takes". */
	public static Judgement advice(Judgement judgement) {
		if (judgement.refused()) return judgement;
		String reason = judgement.reason().isBlank() ? "Put in what it takes to make it." : judgement.reason();
		return Judgement.refuse(reason, judgement.needs());
	}

	// --- crafting tables ---

	/** Make Recipe on a table ({@code table} already locked to {@code signature}). */
	static void judgeTable(AiCraftingManager manager, ServerPlayer player, SharedCraftingContainer table,
			RecipeSignature signature) {
		TableStation at = tableStation(player, table);
		ServerLevel level = at.level();
		BlockPos pos = at.pos();
		String station = at.key();
		String name = at.name();
		String about = at.about();
		REFUSALS.remove(table);
		String objection = objection(player.level(), table);
		if (objection != null) {
			refuseByRule(player, player.containerMenu.containerId, table, signature, objection);
			table.unlock(signature);
			return;
		}
		JudgeRequest request = request(player, station, name, about, signature.ingredients(), signature.width(), null,
				level, pos);
		int containerId = player.containerMenu.containerId;
		JudgeNetworking.sendView(player, containerId, JudgeView.judging(request.request()));
		String stationKey = station;
		holdForJudge(table);
		CraftJudging.judge(player.level().getServer(), request).whenComplete((outcome, failure) -> {
			releaseFromJudge(table);
			if (failure != null) {
				table.unlock(signature);
				failed(player, containerId, request, failure);
				return;
			}
			Judgement judgement = outcome.judgement();
			show(player, containerId, request, judgement);
			switch (judgement.verdict()) {
				case GRANT -> table.finishGeneration(signature, grant(manager, player, signature, judgement, stationKey));
				case BUILD -> {
					if (claimGoal(player, judgement)) {
						manager.startCraftingJob(player, table, signature, section(player, request, judgement), stationKey,
								request, judgement);
					} else {
						table.unlock(signature);
					}
				}
				case REFUSE -> {
					REFUSALS.put(table, new Refusal(signature, RefusalDisplay.stack(judgement)));
					table.unlock(signature);
				}
			}
		});
	}

	/** Marks a grid as locked for the judge, so {@link #heldForJudge} keeps the lock sweep off it. */
	static void holdForJudge(Object grid) {
		JUDGING_TABLES.add(grid);
	}

	static void releaseFromJudge(Object grid) {
		JUDGING_TABLES.remove(grid);
	}

	/** Whether the judge is still answering for this grid (its lock has no job yet but is not orphaned). */
	static boolean heldForJudge(Object grid) {
		return JUDGING_TABLES.contains(grid);
	}

	private static boolean grant(AiCraftingManager manager, ServerPlayer player, RecipeSignature signature,
			Judgement judgement, String station) {
		try {
			manager.installGrantedRecipe(signature, judgement.item(), judgement.count(), station);
			return true;
		} catch (IOException | RuntimeException failure) {
			player.sendSystemMessage(AiCraftingManager.error("Could not add that recipe: " + AiCraftingManager.safeMessage(failure)));
			LittleChemistry.LOGGER.warn("Could not install a granted recipe", failure);
			return false;
		}
	}

	// --- generated workstations ---

	/**
	 * Make Recipe on a generated workstation (already locked): judged at its content id. A refusal or failure calls
	 * {@code release}; a grant or build starts the workstation's job with the judge's decision (a workstation recipe
	 * carries process data only its job can write, so even a grant runs the job, told to answer with that item).
	 */
	static void judgeWorkstation(ServerPlayer player, DynamicBlockEntity workstation, DynamicContentDefinition definition,
			WorkstationRecipeSignature signature, Consumer<JsonObject> build, Runnable release) {
		List<ItemStack> slots = new ArrayList<>();
		List<String> names = new ArrayList<>();
		for (WorkstationRecipeSignature.Ingredient ingredient : signature.ingredients()) {
			slots.add(ingredient.stack().copyWithCount(Math.max(1, ingredient.count())));
			names.add(ingredient.slotId());
		}
		ServerLevel level = (ServerLevel) workstation.getLevel();
		JudgeRequest request = request(player, Engine.NAMESPACE + ":" + definition.name(), definition.displayName(),
				definition.description(), slots, 0, names, level, workstation.getBlockPos());
		int containerId = player.containerMenu.containerId;
		JudgeNetworking.sendView(player, containerId, JudgeView.judging(request.request()));
		CraftJudging.judge(player.level().getServer(), request).whenComplete((outcome, failure) -> {
			if (failure != null) {
				release.run();
				failed(player, containerId, request, failure);
				return;
			}
			Judgement judgement = outcome.judgement();
			show(player, containerId, request, judgement);
			switch (judgement.verdict()) {
				case GRANT -> build.accept(CraftRequestSection.requiring(request.request(), judgement.item(),
						judgement.count(), judgement.reason()));
				case BUILD -> {
					if (claimGoal(player, judgement)) build.accept(section(player, request, judgement));
					else release.run();
				}
				case REFUSE -> release.run();
			}
		});
	}

	// --- shared ---

	static JudgeRequest request(ServerPlayer player, String stationKey, String stationName, String about,
			List<ItemStack> slots, int width, @Nullable List<String> slotNames, @Nullable ServerLevel level,
			@Nullable BlockPos pos) {
		String text = JudgeNetworking.request(player, player.containerMenu.containerId);
		JsonObject base = new JsonObject();
		if (about != null && !about.isBlank()) base.addProperty("about", about);
		List<ItemStack> inputs = slots.stream().filter(stack -> !stack.isEmpty()).toList();
		JsonObject station = JudgeHooks.station(level, pos, stationKey, inputs, base);
		return new JudgeRequest(LittleChemistryHost.host().namespace(), stationKey, stationName, station,
				JudgeItems.describe(slots, width, slotNames), JudgeItems.key(slots, width), text, player.getUUID(),
				null, inputs);
	}

	static JsonObject section(ServerPlayer player, JudgeRequest request, Judgement judgement) {
		JsonObject section = CraftRequestSection.of(request.request(), judgement.name(), judgement.brief(), judgement.goal());
		var goals = judgement.goal() == null ? null : CraftJudging.goals(player.level().getServer());
		var goal = goals == null ? null : goals.find(judgement.goal()).orElse(null);
		if (goal != null && !goal.produces().isEmpty()) {
			CraftRequestSection.withProduces(section, com.yeyito.littlechemistry.crafting.judge.GoalProduce.listToJson(goal.produces()));
		}
		return section;
	}

	/** One job per goal: false (and the player told) when the goal is already being invented elsewhere. */
	private static boolean claimGoal(ServerPlayer player, Judgement judgement) {
		if (judgement.goal() == null || CraftJudging.claimGoal(player.level().getServer(), judgement.goal())) return true;
		player.sendSystemMessage(Component.literal("[Little Chemistry] " + judgement.name()
				+ " is being invented right now; once it exists, this craft gives it.").withStyle(ChatFormatting.YELLOW));
		return false;
	}

	/** The judged build or grant finished as {@code output}: the same request now grants it, its goal is made. */
	static void built(MinecraftServer server, @Nullable JudgeRequest request, @Nullable Judgement judgement,
			String output, int count, Set<UUID> requesters) {
		if (request != null && judgement != null) CraftJudging.built(server, request, judgement, output, count);
	}

	/**
	 * Ingredient uses with LC's hand-tool rule: hand tools (tag {@code little_chemistry:hand_tools}) are never used
	 * up; damageable ones lose one durability, others stay. {@code declared} may be empty (defaults).
	 */
	static List<CraftingIngredientUse> toolUses(List<ItemStack> ingredients, List<CraftingIngredientUse> declared) {
		boolean anyTool = false;
		for (ItemStack ingredient : ingredients) {
			if (!ingredient.isEmpty() && (ingredient.is(HAND_TOOLS) || CraftJudging.goalTool(ingredient))) anyTool = true;
		}
		if (!anyTool) return declared;
		List<CraftingIngredientUse> uses = new ArrayList<>(ingredients.size());
		for (int slot = 0; slot < ingredients.size(); slot++) {
			ItemStack ingredient = ingredients.get(slot);
			CraftingIngredientUse use = declared.size() == ingredients.size() ? declared.get(slot) : CraftingIngredientUse.DEFAULT;
			if (!ingredient.isEmpty() && (ingredient.is(HAND_TOOLS) || CraftJudging.goalTool(ingredient))) {
				use = ingredient.isDamageableItem() ? CraftingIngredientUse.DAMAGE : CraftingIngredientUse.KEEP;
			}
			uses.add(use);
		}
		return uses;
	}

	private static void show(ServerPlayer player, int containerId, JudgeRequest request, Judgement judgement) {
		JudgeNetworking.sendView(player, containerId, JudgeView.of(request.request(), judgement));
		echo(player, containerId, chat(judgement));
	}

	/** Menus whose screen shows the verdict itself (no chat echo while it is open). */
	private static volatile java.util.function.Predicate<net.minecraft.world.inventory.AbstractContainerMenu> verdictUi =
			menu -> menu instanceof net.minecraft.world.inventory.CraftingMenu;

	/** Sets which open menus show verdicts on screen; others (and a closed screen) get the verdict in chat. */
	public static void verdictUi(java.util.function.Predicate<net.minecraft.world.inventory.AbstractContainerMenu> shows) {
		verdictUi = shows;
	}

	private static void echo(ServerPlayer player, int containerId, Component message) {
		var menu = player.containerMenu;
		if (menu != null && menu.containerId == containerId && verdictUi.test(menu)) return;
		player.sendSystemMessage(message);
	}

	public static MutableComponent chat(Judgement judgement) {
		return switch (judgement.verdict()) {
			case GRANT -> {
				ItemStack item = RecipeOutputs.stack(judgement.item(), Math.max(1, Math.min(judgement.count(), 64)));
				yield Component.literal("[Little Chemistry] Recipe found: " + (judgement.count() > 1 ? judgement.count() + " × " : ""))
						.withStyle(ChatFormatting.GREEN)
						.append(item.isEmpty() ? Component.literal(judgement.item()) : item.getHoverName());
			}
			case BUILD -> Component.literal("[Little Chemistry] Approved: " + judgement.name() + ". "
					+ judgement.reason()).withStyle(ChatFormatting.GRAY);
			case REFUSE -> {
				MutableComponent text = Component.literal("[Little Chemistry] " + judgement.reason())
						.withStyle(ChatFormatting.RED);
				List<Requirement> needs = judgement.orderedNeeds();
				if (!needs.isEmpty()) {
					text.append(Component.literal(" Needs: ").withStyle(ChatFormatting.DARK_RED));
					for (int index = 0; index < needs.size(); index++) {
						Requirement need = needs.get(index);
						if (index > 0) text.append(Component.literal(", ").withStyle(ChatFormatting.DARK_RED));
						text.append(Component.literal(need.name() + (need.exists() ? "" : " (new goal)"))
								.withStyle(need.exists() ? ChatFormatting.WHITE : ChatFormatting.GOLD));
					}
				}
				yield text;
			}
		};
	}

	private static void failed(ServerPlayer player, int containerId, JudgeRequest request, Throwable failure) {
		String reason = AiCraftingManager.safeMessage(failure);
		JudgeNetworking.sendView(player, containerId, JudgeView.failed(request.request(), reason));
		player.sendSystemMessage(AiCraftingManager.error("The judge could not answer: " + reason));
	}

	// --- goals declared as data ---

	/**
	 * Seeds goals from every {@code data/<namespace>/craft_goals/*.json}: {@code {"goals":[{"id","name","description",
	 * "station","kind","neededFor":[...],"hint"}]}}.
	 */
	static void seedGoals(MinecraftServer server) {
		var registry = CraftJudging.goals(server);
		if (registry == null) return;
		List<GoalSeed> seeds = new ArrayList<>();
		Map<Identifier, Resource> files = server.getResourceManager().listResources("craft_goals",
				id -> id.getPath().endsWith(".json"));
		files.forEach((id, resource) -> {
			try (Reader reader = resource.openAsReader()) {
				seeds.addAll(parseSeeds(JsonParser.parseReader(reader), id.getNamespace()));
			} catch (IOException | RuntimeException broken) {
				LittleChemistry.LOGGER.warn("Could not read goal seeds {}: {}", id, broken.toString());
			}
		});
		if (!seeds.isEmpty()) registry.seed(seeds);
	}

	static List<GoalSeed> parseSeeds(JsonElement root, String source) {
		List<GoalSeed> seeds = new ArrayList<>();
		if (!(root instanceof JsonObject object) || !(object.get("goals") instanceof JsonArray goals)) return seeds;
		for (JsonElement element : goals) {
			if (!(element instanceof JsonObject goal) || !goal.has("name")) continue;
			List<String> needed = new ArrayList<>();
			if (goal.get("neededFor") instanceof JsonArray array) array.forEach(value -> needed.add(value.getAsString()));
			seeds.add(new GoalSeed(string(goal, "id"), string(goal, "name"), string(goal, "description"),
					string(goal, "station"), string(goal, "kind"), string(goal, "hint"), needed,
					com.yeyito.littlechemistry.crafting.judge.GoalProduce.listFromJson(goal.get("produces")), source));
		}
		return seeds;
	}

	private static String string(JsonObject object, String field) {
		return object.has(field) && object.get(field).isJsonPrimitive() ? object.get(field).getAsString() : null;
	}
}
