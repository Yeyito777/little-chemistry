package com.yeyito.littlechemistry.ai.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.crafting.RecipeOutputs;
import com.yeyito.littlechemistry.crafting.judge.CraftJudge;
import com.yeyito.littlechemistry.crafting.judge.Goal;
import com.yeyito.littlechemistry.crafting.judge.GoalRegistry;
import com.yeyito.littlechemistry.crafting.judge.JudgeContext;
import com.yeyito.littlechemistry.crafting.judge.JudgeEvents;
import com.yeyito.littlechemistry.crafting.judge.JudgeHooks;
import com.yeyito.littlechemistry.crafting.judge.JudgeItems;
import com.yeyito.littlechemistry.crafting.judge.JudgeProfile;
import com.yeyito.littlechemistry.crafting.judge.JudgeRequest;
import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.crafting.judge.Judgement;
import com.yeyito.littlechemistry.crafting.judge.JudgementStore;
import com.yeyito.littlechemistry.crafting.judge.Requirement;
import com.yeyito.littlechemistry.host.LcRuntime;
import com.yeyito.littlechemistry.host.RuntimeEvents;
import com.yeyito.littlechemistry.host.RuntimeHost;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.runtime.RuntimeStorage;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The runtime's crafting judge: a host enables it with a {@link JudgeProfile}, then asks {@link #judge} before it
 * starts any build. Answers are persisted per (host, station, items, request) and checked against the world: granted
 * ids must exist, a new item named like an existing one or a goal becomes that item or goal, and every missing thing
 * that does not exist yet becomes a {@link Goal}. Server thread, except the judge itself.
 */
public final class CraftJudging {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/judge");
	private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
	private static final Map<String, JudgeProfile> PROFILES = new ConcurrentHashMap<>();
	private static volatile @Nullable State state;
	private static boolean registered;
	private static final long GOAL_CLAIM_MILLIS = 40 * 60_000L;

	private CraftJudging() {
	}

	/** What a judge call produced: the (checked) judgement, whether it came from the store, and how long it took. */
	public record Outcome(JudgeRequest request, Judgement judgement, boolean cached, long millis) {
	}

	/** Turns on judging for {@code host}'s crafting requests. Call from the host's initializer. */
	public static void enable(RuntimeHost host, JudgeProfile profile) {
		PROFILES.put(host.namespace(), profile);
		register();
	}

	public static boolean enabled(String host) {
		return PROFILES.containsKey(host);
	}

	public static @Nullable JudgeProfile profile(String host) {
		return PROFILES.get(host);
	}

	/** Server lifecycle and catalog listeners (once). */
	public static synchronized void register() {
		if (registered) return;
		registered = true;
		ServerLifecycleEvents.SERVER_STARTED.register(CraftJudging::start);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> state = null);
		RuntimeEvents.CONTENT_COMMITTED.register((server, host, definition, requesters) -> contentCommitted(server, definition));
		RuntimeEvents.CONTENT_DELETED.register(CraftJudging::contentDeleted);
		JudgeEvents.GOALS_CHANGED.register(server -> server.getPlayerList().getPlayers().forEach(CraftJudging::syncGoals));
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register(
				(handler, sender, server) -> syncGoals(handler.player));
	}

	/** Sends the world's goals to one player. */
	public static void syncGoals(net.minecraft.server.level.ServerPlayer player) {
		State current = state;
		if (current == null || current.server != player.level().getServer()) return;
		String uuid = player.getUUID().toString();
		List<com.yeyito.littlechemistry.crafting.judge.GoalView> views = new ArrayList<>();
		for (Goal goal : current.goals.all()) {
			ItemStack icon = goal.open() || goal.madeAs() == null ? ItemStack.EMPTY : RecipeOutputs.prototype(goal.madeAs());
			views.add(new com.yeyito.littlechemistry.crafting.judge.GoalView(goal.id(), goal.name(), goal.description(),
					goal.station(), !goal.open(), icon, goal.askedBy().contains(uuid), goal.neededFor()));
		}
		com.yeyito.littlechemistry.crafting.judge.JudgeNetworking.sendGoals(player, views);
	}

	private static void start(MinecraftServer server) {
		GoalRegistry goals = new GoalRegistry(RuntimeStorage.worldFile(server, GoalRegistry.FILE)).load();
		JudgementStore store = new JudgementStore(RuntimeStorage.worldFile(server, JudgementStore.FILE)).load();
		State started = new State(server, goals, store);
		goals.onChange(() -> JudgeEvents.GOALS_CHANGED.invoker().changed(server));
		state = started;
	}

	private static State state(MinecraftServer server) {
		State current = state;
		if (current == null || current.server != server) throw new IllegalStateException("The judge is not running");
		return current;
	}

	/** The world's goals, or null before the server started. */
	public static @Nullable GoalRegistry goals(MinecraftServer server) {
		State current = state;
		return current != null && current.server == server ? current.goals : null;
	}

	public static @Nullable JudgementStore store(MinecraftServer server) {
		State current = state;
		return current != null && current.server == server ? current.store : null;
	}

	/**
	 * Judges a request. Completes on the server thread; fails when the host has no judge or the judge could not answer
	 * (the caller then tells the player and builds nothing). Concurrent calls for the same key share one judge run.
	 */
	public static CompletableFuture<Outcome> judge(MinecraftServer server, JudgeRequest request) {
		long started = System.nanoTime();
		State current = state(server);
		JudgeProfile profile = PROFILES.get(request.host());
		if (profile == null) return CompletableFuture.failedFuture(new IllegalStateException("No judge for " + request.host()));
		Judgement exact = produced(current, request);
		if (exact != null) return CompletableFuture.completedFuture(finish(current, request, exact, true, started));
		Judgement ruled = JudgeHooks.filter(request, null);
		if (ruled != null) {
			Judgement checked = checked(current, request, ruled);
			return CompletableFuture.completedFuture(finish(current, request, checked, true, started));
		}
		Judgement stored = current.store.find(request.key());
		if (stored != null) {
			if (stored.verdict() != Judgement.Verdict.GRANT || RecipeOutputs.available(stored.item())) {
				// Re-checked: a build for a goal made since then (or named like content made since) is now a grant.
				Judgement filtered = JudgeHooks.filter(request, checked(current, request, stored));
				return CompletableFuture.completedFuture(finish(current, request, filtered, true, started));
			}
			current.store.remove(request.key());
		}
		CompletableFuture<Judgement> running = current.inFlight.get(request.key());
		if (running == null) {
			JudgeContext context = context(request, profile);
			CraftJudge judge = profile.judge() != null ? profile.judge()
					: new ModelCraftJudge(profile, hostApp(request.host()));
			CompletableFuture<Judgement> started_ = new CompletableFuture<>();
			current.inFlight.put(request.key(), started_);
			running = started_;
			EXECUTOR.submit(() -> {
				try {
					started_.complete(judge.judge(request, context));
				} catch (Throwable failure) {
					started_.completeExceptionally(failure);
				}
			});
		}
		CompletableFuture<Outcome> outcome = new CompletableFuture<>();
		running.whenComplete((judgement, failure) -> server.execute(() -> {
			current.inFlight.remove(request.key());
			if (state != current) {
				outcome.completeExceptionally(new IllegalStateException("The server stopped"));
				return;
			}
			if (failure != null) {
				LOGGER.warn("The judge could not answer {}: {}", request.key(), failure.toString());
				outcome.completeExceptionally(failure);
				return;
			}
			try {
				Judgement checked = checked(current, request, judgement);
				Judgement existing = current.store.find(request.key());
				if (existing == null) current.store.put(request, checked);
				else checked = existing;
				Judgement filtered = JudgeHooks.filter(request, checked);
				outcome.complete(finish(current, request, filtered, false, started));
			} catch (RuntimeException invalid) {
				outcome.completeExceptionally(invalid);
			}
		}));
		return outcome;
	}

	private static Outcome finish(State current, JudgeRequest request, Judgement judgement, boolean cached, long started) {
		long millis = (System.nanoTime() - started) / 1_000_000L;
		LOGGER.info("Judged {} at {} \"{}\" -> {} in {} ms{}", request.itemsKey(), request.stationKey(), request.request(),
				judgement.toJson(), millis, cached ? " (stored)" : "");
		JudgeEvents.JUDGED.invoker().judged(current.server, request, judgement, cached, millis);
		return new Outcome(request, judgement, cached, millis);
	}

	/** A build for {@code key} finished as content {@code name}: the same request now grants it, and its goal is made. */
	public static void built(MinecraftServer server, JudgeRequest request, Judgement judgement, String name, int count) {
		State current = state;
		if (current == null || current.server != server) return;
		current.store.put(request, Judgement.grant(name, Math.max(1, Math.min(64, count)), judgement.reason()));
		if (judgement.goal() != null) current.goals.markMade(judgement.goal(), name);
	}

	/** Forgets a stored judgement (an operator's re-roll, or a build that failed for good). */
	public static void forget(MinecraftServer server, JudgeRequest request) {
		State current = state;
		if (current != null && current.server == server) current.store.remove(request.key());
	}

	// --- goals: one job each, and their exact recipes once made ---

	/**
	 * Claims the one build job a goal may have at a time; false when another is running (the caller tells its player
	 * instead of starting a duplicate). Release with {@link #releaseGoal} when the job ends either way; a claim also
	 * lapses after the job time limit, so a lost release never locks a goal.
	 */
	public static boolean claimGoal(MinecraftServer server, String goalId) {
		State current = state;
		if (current == null || current.server != server || goalId == null) return true;
		long now = System.currentTimeMillis();
		Long until = current.goalJobs.get(goalId);
		if (until != null && until > now) return false;
		current.goalJobs.put(goalId, now + GOAL_CLAIM_MILLIS);
		return true;
	}

	public static void releaseGoal(MinecraftServer server, String goalId) {
		State current = state;
		if (current != null && current.server == server && goalId != null) current.goalJobs.remove(goalId);
	}

	/** Whether {@code stack} is a made goal that is a tool (its produces are crafted beside it; it is not used up). */
	public static boolean goalTool(ItemStack stack) {
		State current = state;
		if (current == null || stack.isEmpty()) return false;
		String id = JudgeItems.id(stack);
		for (Goal goal : current.goals.all()) {
			if (!goal.open() && goal.madeAs() != null && !goal.produces().isEmpty()
					&& id.equals(Engine.NAMESPACE + ":" + goal.madeAs()) && !isStationGoal(goal)) return true;
		}
		return false;
	}

	private static boolean isStationGoal(Goal goal) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(goal.madeAs());
		return definition != null && definition.workstation() != null;
	}

	/**
	 * The exact grant a made goal's {@code produces} gives for these inputs at this station (no AI, no storage), or
	 * null. Cheap enough to call on every grid change, so hosts can show it live in a result slot.
	 */
	public static @Nullable Judgement produce(MinecraftServer server, String stationKey, List<ItemStack> inputs) {
		State current = state;
		if (current == null || inputs == null || inputs.isEmpty()) return null;
		return produced(current, new JudgeRequest("produce", stationKey, null, null, null, "produce", "", null, null, inputs));
	}

	/** The exact grant of a made goal's {@code produces} for this request, or null. */
	static @Nullable Judgement produced(State current, JudgeRequest request) {
		for (Goal goal : current.goals.all()) {
			if (goal.open() || goal.madeAs() == null || goal.produces().isEmpty() || !RecipeOutputs.available(goal.madeAs())) {
				continue;
			}
			String madeId = Engine.NAMESPACE + ":" + goal.madeAs();
			boolean atStation = request.stationKey().equals(madeId);
			boolean withTool = request.inputs().stream().anyMatch(stack -> JudgeItems.id(stack).equals(madeId));
			if (!atStation && !withTool) continue;
			for (com.yeyito.littlechemistry.crafting.judge.GoalProduce produce : goal.produces()) {
				if (!produce.matches(request.inputs(), stack -> !atStation && JudgeItems.id(stack).equals(madeId))) continue;
				String output = resolve(produce.item());
				if (output == null) continue;
				return Judgement.grant(output, produce.count(), "The " + goal.name() + " makes this.");
			}
		}
		return null;
	}

	// --- checking an answer against the world ---

	static Judgement checked(State current, JudgeRequest request, Judgement judgement) {
		Judgement result = checkedVerdict(current, request, judgement);
		return result.refused() || judgement.cost().isEmpty() ? result : result.withCost(judgement.cost());
	}

	private static Judgement checkedVerdict(State current, JudgeRequest request, Judgement judgement) {
		return switch (judgement.verdict()) {
			case GRANT -> {
				String claimed = JudgeHooks.grantable(request, judgement.item());
				if (claimed != null) yield Judgement.grant(claimed, judgement.count(), judgement.reason());
				String output = resolve(judgement.item());
				if (output != null) yield Judgement.grant(output, judgement.count(), judgement.reason());
				// Not an existing id: the judge meant something new.
				String name = JudgeText.label(judgement.item().replaceAll("^[a-z0-9_.-]+:", "").replace('_', ' '),
						Judgement.MAX_NAME);
				yield checked(current, request, Judgement.build(titleCase(name), judgement.reason(), judgement.count(),
						null, judgement.reason()));
			}
			case BUILD -> {
				Goal goal = judgement.goal() == null ? null : current.goals.find(judgement.goal()).orElse(null);
				if (goal == null) goal = current.goals.find(judgement.name()).orElse(null);
				if (goal != null && !goal.open() && goal.madeAs() != null && RecipeOutputs.available(goal.madeAs())) {
					yield Judgement.grant(goal.madeAs(), judgement.count(), judgement.reason());
				}
				String existing = byName(judgement.name());
				if (existing != null) yield Judgement.grant(existing, judgement.count(), judgement.reason());
				if (goal != null && goal.open()) {
					String brief = judgement.brief().isEmpty() ? goal.description() : judgement.brief();
					yield Judgement.build(goal.name(), brief, judgement.count(), goal.id(), judgement.reason());
				}
				yield Judgement.build(judgement.name(), judgement.brief(), judgement.count(), null, judgement.reason());
			}
			case REFUSE -> {
				List<Requirement> needs = new ArrayList<>();
				for (Requirement need : judgement.needs()) {
					if (!isCurrentStation(request, need)) needs.add(checkedNeed(current, request, need));
				}
				Judgement refused = Judgement.refuse(judgement.reason(), needs);
				yield refused.withNeeds(refused.orderedNeeds());
			}
		};
	}

	/**
	 * A station need that names the station the player is already at (e.g. "Bare Hands 2x2 Inventory Grid" when asked
	 * in the 2x2 grid) is not a requirement: dropped, so it never opens a goal.
	 */
	public static boolean isCurrentStation(JudgeRequest request, Requirement need) {
		if (need.kind() != Requirement.Kind.STATION) return false;
		String name = JudgeText.requestKey(need.name());
		if (name.equals(JudgeText.requestKey(request.stationName()))) return true;
		if (need.item() != null && need.item().equals(request.stationKey())) return true;
		return JudgeRequest.HANDS.equals(request.stationKey())
				&& (name.contains("bare hand") || name.contains("inventory grid") || name.equals("hands"));
	}

	private static Requirement checkedNeed(State current, JudgeRequest request, Requirement need) {
		String item = need.item() == null ? null : resolve(need.item());
		// A host's own registered item (a hand-made station or tool) exists even though no recipe may hand it out.
		if (item == null && need.item() != null) item = RecipeOutputs.registeredItem(need.item());
		if (item == null) item = byName(need.name());
		if (item != null) return new Requirement(need.kind(), need.name(), item, need.description(), null);
		Goal existing = current.goals.find(need.name()).orElse(null);
		if (existing != null && !existing.open() && existing.madeAs() != null && RecipeOutputs.available(existing.madeAs())) {
			return new Requirement(need.kind(), existing.name(), existing.madeAs(), need.description(), null);
		}
		if (need.kind() == Requirement.Kind.TIER) return need;
		String kind = need.kind() == Requirement.Kind.STATION ? "workstation" : "";
		String askedBy = request.requester() == null ? "judge" : request.requester().toString();
		String wanted = request.request().isEmpty() ? "" : request.request();
		Goal goal = current.goals.open(need.name(), need.description(), need.kind() == Requirement.Kind.STATION ? ""
				: request.stationName(), kind, "", wanted.isEmpty() ? List.of() : List.of(wanted), askedBy);
		return new Requirement(need.kind(), goal.name(), null,
				need.description().isEmpty() ? goal.description() : need.description(), goal.id());
	}

	/** The stored output for an id the judge wrote, or null when nothing usable has it. */
	static @Nullable String resolve(String id) {
		if (id == null || id.isBlank()) return null;
		try {
			String output = RecipeOutputs.resolveExisting(id, DynamicContentCatalog::find);
			return RecipeOutputs.available(output) ? output : null;
		} catch (IllegalArgumentException unknown) {
			return null;
		}
	}

	/** An existing item whose name is exactly {@code name} (generated content first, then vanilla), or null. */
	static @Nullable String byName(String name) {
		String key = JudgeText.requestKey(name);
		if (key.isEmpty()) return null;
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			if (JudgeText.requestKey(definition.displayName()).equals(key) && RecipeOutputs.available(definition.name())) {
				return definition.name();
			}
		}
		String vanilla = VanillaNames.index().get(key);
		return vanilla != null && RecipeOutputs.isGivable(Identifier.parse(vanilla)) ? vanilla : null;
	}

	private static String titleCase(String text) {
		StringBuilder out = new StringBuilder();
		for (String word : text.split(" ")) {
			if (word.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return out.toString();
	}

	// --- context ---

	private static JudgeContext context(JudgeRequest request, JudgeProfile profile) {
		State current = state;
		StringBuilder words = new StringBuilder(request.request());
		request.items().forEach(item -> {
			if (item instanceof JsonObject object && object.has("name")) words.append(' ').append(object.get("name").getAsString());
		});
		List<Goal> goals = current == null ? List.of() : current.goals.relevant(words.toString(), profile.goalLines());
		return new JudgeContext(goals, catalog(words.toString(), profile.catalogLines()));
	}

	/** Existing generated content, most relevant to {@code text} first, then newest; descriptions for the top few. */
	static JsonArray catalog(String text, int limit) {
		JsonArray lines = new JsonArray();
		if (limit <= 0) return lines;
		List<DynamicContentDefinition> definitions = new ArrayList<>(DynamicContentCatalog.definitions());
		java.util.Collections.reverse(definitions);
		Set<String> words = GoalWords.words(text);
		Map<DynamicContentDefinition, Integer> scores = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			int score = 0;
			for (String word : GoalWords.words(definition.displayName())) if (words.contains(word)) score += 3;
			scores.put(definition, score);
		}
		definitions.sort(Comparator.comparingInt(definition -> -scores.get(definition)));
		for (int index = 0; index < Math.min(limit, definitions.size()); index++) {
			DynamicContentDefinition definition = definitions.get(index);
			JsonObject line = new JsonObject();
			line.addProperty("id", Engine.NAMESPACE + ":" + definition.name());
			line.addProperty("name", definition.displayName());
			if (index < 24 && definition.description() != null && !definition.description().isBlank()) {
				line.addProperty("about", JudgeText.line(definition.description(), 100));
			}
			lines.add(line);
		}
		return lines;
	}

	private static String hostApp(String host) {
		RuntimeHost runtimeHost = LcRuntime.hostOrFallback(host);
		return runtimeHost.exocortexApp();
	}

	// --- catalog listeners ---

	private static void contentCommitted(MinecraftServer server, DynamicContentDefinition definition) {
		State current = state;
		if (current == null || current.server != server) return;
		current.goals.find(definition.displayName()).filter(Goal::open)
				.ifPresent(goal -> current.goals.markMade(goal.id(), definition.name()));
	}

	private static void contentDeleted(MinecraftServer server, Set<String> names) {
		State current = state;
		if (current == null || current.server != server) return;
		Set<String> ids = new java.util.HashSet<>();
		for (String name : names) ids.add(Engine.NAMESPACE + ":" + name);
		current.store.forget(names, key -> JudgeItems.references(key, ids));
		current.goals.reopenMadeBy(names);
	}

	private static final class State {
		final MinecraftServer server;
		final GoalRegistry goals;
		final JudgementStore store;
		final Map<String, CompletableFuture<Judgement>> inFlight = new ConcurrentHashMap<>();
		final Map<String, Long> goalJobs = new ConcurrentHashMap<>();

		State(MinecraftServer server, GoalRegistry goals, JudgementStore store) {
			this.server = server;
			this.goals = goals;
			this.store = store;
		}
	}

	/** Lower-cased English names of registered items, for matching names the judge writes. */
	static final class VanillaNames {
		private static volatile Map<String, String> index;

		static Map<String, String> index() {
			Map<String, String> current = index;
			if (current != null) return current;
			Map<String, String> built = new HashMap<>();
			for (Item item : BuiltInRegistries.ITEM) {
				if (item == Items.AIR) continue;
				Identifier id = BuiltInRegistries.ITEM.getKey(item);
				if (!"minecraft".equals(id.getNamespace())) continue;
				String name = JudgeText.requestKey(new ItemStack(item).getHoverName().getString());
				if (!name.isEmpty()) built.putIfAbsent(name, id.toString());
				built.putIfAbsent(JudgeText.requestKey(id.getPath().replace('_', ' ')), id.toString());
			}
			index = Map.copyOf(built);
			return index;
		}
	}

	/** Word sets shared with goal relevance. */
	static final class GoalWords {
		static Set<String> words(String text) {
			Set<String> words = new java.util.HashSet<>();
			for (String word : JudgeText.requestKey(text == null ? "" : text.replace('_', ' ').replace(':', ' ')).split(" ")) {
				if (word.length() >= 3) words.add(word.endsWith("s") && word.length() > 3 ? word.substring(0, word.length() - 1) : word);
			}
			return words;
		}
	}
}
