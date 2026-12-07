package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.network.NpcChatPayload;
import com.yeyito.littlechemistry.progression.DynamicProgressionSpec;
import com.yeyito.littlechemistry.progression.DynamicQuest;
import com.yeyito.littlechemistry.progression.DynamicQuestStart;
import com.yeyito.littlechemistry.progression.Progression;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Every open NPC conversation on the server. One player talks to one NPC at a time; several players may talk to the
 * same NPC at once, each in a private conversation the others never see (they only hear its lines when near). Model
 * turns run on virtual threads; everything that touches the game runs on the server thread.
 */
public final class NpcConversations {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/npc");
	public static final String FOLLOW_STATE = "npc_follow";
	public static final String TALKING_STATE = "talking";
	public static final String EMOTE_STATE = "emote";
	private static final int MAX_HISTORY = 40;

	private final MinecraftServer server;
	private final NpcModel model;
	private final Path configFile;
	private final NpcMemoryStore memory;
	private final NpcLimits limits = new NpcLimits();
	private final Map<UUID, Session> byPlayer = new HashMap<>();
	private final Map<UUID, Entity> followers = new HashMap<>();
	private final Map<UUID, Long> emoteEnds = new HashMap<>();
	private NpcConfig config;
	private List<DynamicContentDefinition> seenCatalog;
	private Set<String> npcNames = Set.of();
	private boolean seenOnce;
	private final AtomicLong messages = new AtomicLong();
	private final AtomicLong outputTokens = new AtomicLong();
	private final AtomicLong contextTokens = new AtomicLong();
	private final AtomicLong replyMillis = new AtomicLong();
	private final AtomicLong failures = new AtomicLong();
	private final AtomicLong notesWritten = new AtomicLong();
	private final AtomicLong notesOutputTokens = new AtomicLong();
	private final AtomicLong notesContextTokens = new AtomicLong();

	/** One player's conversation with one NPC. */
	final class Session implements NpcCharacter.Talk {
		final ServerPlayer player;
		final Mob npc;
		/** The generated NPC's content name, or a character's memory key. */
		final String content;
		/** Null for generated NPCs. */
		final NpcCharacter character;
		DynamicNpcSpec spec;
		String conversation;
		String systemPrompt;
		final List<NpcChatPayload.Line> lines = new ArrayList<>();
		final LinkedHashSet<String> offers = new LinkedHashSet<>();
		final List<String> outcomes = new ArrayList<>();
		int turns;
		boolean typing;
		boolean closing;
		long lastActivity;

		Session(ServerPlayer player, Mob npc, String content, DynamicNpcSpec spec, NpcCharacter character) {
			this.player = player;
			this.npc = npc;
			this.content = content;
			this.spec = spec;
			this.character = character;
			this.lastActivity = System.currentTimeMillis();
		}

		@Override
		public ServerPlayer player() {
			return player;
		}

		@Override
		public void note(String text) {
			NpcConversations.this.note(this, text);
		}

		@Override
		public void outcome(String text) {
			if (text != null && !text.isBlank()) outcomes.add(text);
		}

		@Override
		public long today() {
			return NpcConversations.this.today();
		}

		@Override
		public void say(String text) {
			if (text == null || text.isBlank()) return;
			add(NpcChatPayload.Line.NPC, text);
			NpcSpeech.say((ServerLevel) npc.level(), npc, spec.name(), text, config, player);
		}

		void add(int speaker, String text) {
			lines.add(new NpcChatPayload.Line(speaker, text));
			while (lines.size() > MAX_HISTORY) lines.removeFirst();
		}
	}

	public NpcConversations(MinecraftServer server, NpcModel model, Path configFile) {
		this.server = server;
		this.model = model;
		this.configFile = configFile;
		this.config = NpcConfig.load(configFile);
		this.memory = new NpcMemoryStore(RuntimeStorage.worldRoot(server)
				.resolve("npc-memory.json"));
	}

	public NpcConfig config() {
		return config;
	}

	public void reloadConfig() {
		config = NpcConfig.load(configFile);
	}

	public NpcMemoryStore memory() {
		return memory;
	}

	/** Whether players can talk to this entity: a generated NPC or a registered {@link NpcCharacter}. */
	public static boolean canTalk(Entity entity) {
		return spec(entity) != null || NpcCharacter.of(entity) != null;
	}

	/** The NPC persona of an entity, or null when it is not a talking NPC. */
	public static DynamicNpcSpec spec(Entity entity) {
		if (!(entity instanceof DynamicCarrierEntity carrier)) return null;
		DynamicContentDefinition definition = carrier.definition();
		return definition == null ? null : NpcDefinitions.npc(definition);
	}

	// ---- opening ----

	/** Right-click or the Talk key: opens (or re-shows) a conversation. False when this is not a talking NPC. */
	public boolean open(ServerPlayer player, Entity entity) {
		NpcCharacter character = spec(entity) == null ? NpcCharacter.of(entity) : null;
		DynamicNpcSpec spec = character != null ? character.spec() : spec(entity);
		Mob npc = character != null ? character.entity() : entity instanceof DynamicCarrierEntity carrier ? carrier : null;
		if (spec == null || npc == null || !npc.isAlive()) return false;
		if (!config.enabled()) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(spec.name()
					+ " has nothing to say (NPC chat is off on this server)."));
			return true;
		}
		if (player.distanceToSqr(npc) > config.maxDistance() * config.maxDistance()) return false;
		Session current = byPlayer.get(player.getUUID());
		if (current != null && current.npc == npc && !current.closing) {
			send(current, false, "");
			return true;
		}
		if (current != null) close(current, "", true);
		if (byPlayer.size() >= config.maxConversations()) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(spec.name()
					+ " is busy; too many conversations on the server right now."));
			return true;
		}
		String key = character != null ? character.key() : ((DynamicCarrierEntity) npc).contentName();
		Session session = new Session(player, npc, key, spec, character);
		byPlayer.put(player.getUUID(), session);
		if (npc instanceof DynamicCarrierEntity carrier) {
			follow(carrier, carrier.dynamicState().contains(FOLLOW_STATE) ? currentFollow(carrier) : null);
		}
		ServerLevel level = (ServerLevel) npc.level();
		String greeting = spec.greetingFor(!memory.notes(session.content, player.getUUID()).isEmpty());
		session.add(NpcChatPayload.Line.NPC, greeting);
		send(session, false, "");
		NpcSpeech.say(level, npc, spec.name(), greeting, config, player);
		emote(session, NpcEmote.WAVE);
		npc.getLookControl().setLookAt(player);
		if (character != null) character.opened(session);
		return true;
	}

	// ---- messages ----

	public void say(ServerPlayer player, String raw) {
		Session session = byPlayer.get(player.getUUID());
		if (session == null || session.closing) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
					"You are not talking to anyone. Right-click a character to talk."));
			return;
		}
		if (session.typing) {
			note(session, session.spec.name() + " is still answering.");
			return;
		}
		String text = NpcBrain.cleanPlayerText(raw, config.maxPlayerChars());
		if (text.isEmpty()) return;
		String refused = limits.tryAcquire(player.getUUID(), System.currentTimeMillis(), config);
		if (refused != null) {
			note(session, refused);
			return;
		}
		session.lastActivity = System.currentTimeMillis();
		if (session.character != null) session.character.beforeTurn(session);
		if (session.systemPrompt == null) prepare(session);
		session.turns++;
		session.add(NpcChatPayload.Line.PLAYER, text);
		session.typing = true;
		ServerLevel level = (ServerLevel) session.npc.level();
		NpcSpeech.bubble(level, session.npc, "…", 20 * 30);
		send(session, false, "");
		String turn = NpcBrain.playerTurn(facts(session), text);
		String history = transcript(session.lines);
		session.outcomes.clear();
		boolean lastTurn = session.turns >= config.maxTurnsPerConversation();
		NpcConfig used = config;
		Thread.ofVirtual().name("Little Chemistry NPC reply").start(() -> {
			long started = System.currentTimeMillis();
			try {
				NpcModel.Turn result = reply(session, turn, history, used);
				messages.incrementAndGet();
				outputTokens.addAndGet(result.outputTokens());
				contextTokens.addAndGet(result.contextTokens());
				replyMillis.addAndGet(System.currentTimeMillis() - started);
				LOGGER.info("NPC {} replied to {} in {} ms ({} output tokens, {} context tokens{})", session.content,
						player.getScoreboardName(), System.currentTimeMillis() - started, result.outputTokens(),
						result.contextTokens(), result.apiCredits() ? ", API credits" : "");
				NpcBrain.Reply reply = NpcBrain.parse(result.text(), used.maxReplyChars());
				server.execute(() -> applyReply(session, reply, lastTurn));
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				server.execute(() -> failed(session, "interrupted"));
			} catch (Exception failure) {
				failures.incrementAndGet();
				LOGGER.warn("NPC {} could not reply to {}: {}", session.content, player.getScoreboardName(),
						failure.getMessage());
				server.execute(() -> failed(session, failure.getMessage()));
			} finally {
				server.execute(limits::release);
			}
		});
	}

	/** Runs one model turn, starting the conversation first and replacing it once if the daemon lost it. */
	private NpcModel.Turn reply(Session session, String turn, String history, NpcConfig used) throws Exception {
		for (int attempt = 0; ; attempt++) {
			String conversation;
			synchronized (session) {
				if (session.conversation == null) {
					String system = session.systemPrompt;
					if (attempt > 0) system = system + "\n\nThe conversation so far (continue it):\n" + history;
					session.conversation = model.open(session.spec.name() + " with "
							+ session.player.getScoreboardName(), system);
				}
				conversation = session.conversation;
			}
			try {
				return model.send(conversation, turn, Duration.ofSeconds(used.replyTimeoutSeconds()));
			} catch (NpcModel.GoneException gone) {
				synchronized (session) {
					session.conversation = null;
				}
				if (attempt >= 1) throw gone;
			}
		}
	}

	/** The lines so far as plain text, for a conversation that has to be started again (server thread). */
	private static String transcript(List<NpcChatPayload.Line> lines) {
		StringBuilder text = new StringBuilder();
		for (NpcChatPayload.Line line : lines) {
			if (line.speaker() == NpcChatPayload.Line.GAME) continue;
			text.append(line.speaker() == NpcChatPayload.Line.NPC ? "You: " : "Player: ").append(line.text())
					.append('\n');
		}
		return text.toString();
	}

	private List<String> facts(Session session) {
		ServerLevel level = (ServerLevel) session.npc.level();
		List<String> facts = new ArrayList<>();
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		String part = time < 1000 ? "dawn" : time < 11500 ? "day" : time < 13500 ? "dusk" : time < 23000 ? "night"
				: "dawn";
		String weather = level.isThundering() ? "thunderstorm" : level.isRaining() ? "rain" : "clear";
		String biome = level.getBiome(session.npc.blockPosition()).getRegisteredName();
		facts.add("time: " + part + ", weather: " + weather + ", place: " + biome.replace("minecraft:", "")
				.replace('_', ' '));
		ItemStack held = session.player.getMainHandItem();
		if (!held.isEmpty()) facts.add(session.player.getScoreboardName() + " holds " + held.getCount() + " "
				+ held.getHoverName().getString());
		if (!session.offers.isEmpty()) {
			List<String> affordable = new ArrayList<>();
			for (String id : session.offers) {
				DynamicNpcTrade trade = session.spec.trade(id);
				if (trade != null && NpcItems.has(session.player.getInventory(), trade.wants())) affordable.add(id);
			}
			facts.add("open offers: " + String.join(", ", session.offers) + "; the player can pay for: "
					+ (affordable.isEmpty() ? "none" : String.join(", ", affordable)));
		}
		List<NpcBrain.Quest> quests = quests(session.content);
		if (!quests.isEmpty()) {
			List<String> states = new ArrayList<>();
			for (NpcBrain.Quest quest : quests) states.add(quest.id() + " " + questState(session, quest.id()));
			facts.add("your quests for " + session.player.getScoreboardName() + ": " + String.join(", ", states));
		}
		if (session.character != null) session.character.facts(session, facts);
		for (String outcome : session.outcomes) facts.add(outcome);
		return facts;
	}

	private void applyReply(Session session, NpcBrain.Reply reply, boolean lastTurn) {
		if (byPlayer.get(session.player.getUUID()) != session || session.closing) return;
		session.typing = false;
		session.lastActivity = System.currentTimeMillis();
		ServerLevel level = (ServerLevel) session.npc.level();
		String say = reply.say().isEmpty() ? "…" : reply.say();
		session.add(NpcChatPayload.Line.NPC, say);
		NpcSpeech.say(level, session.npc, session.spec.name(), say, config, session.player);
		emote(session, reply.emote());
		talking(session, say.length());
		boolean end = false;
		for (NpcBrain.Action action : reply.actions()) {
			if ("end".equals(action.kind())) {
				end = true;
				continue;
			}
			String outcome = act(session, action);
			if (outcome != null) session.outcomes.add(outcome);
		}
		if (end || lastTurn) {
			if (lastTurn && !end) note(session, session.spec.name() + " has said all they will for now.");
			close(session, end ? session.spec.name() + " ended the conversation." : session.spec.name()
					+ " has said all they will for now.", true);
			return;
		}
		send(session, false, "");
	}

	private void failed(Session session, String reason) {
		if (byPlayer.get(session.player.getUUID()) != session || session.closing) return;
		session.typing = false;
		NpcSpeech.clear(session.npc);
		String why = reason == null ? "" : reason.contains("usage limit") ? " (the AI is at its usage limit)"
				: reason.contains("not running") || reason.contains("connection") ? " (the AI is not reachable)" : "";
		session.add(NpcChatPayload.Line.GAME, session.spec.name() + " seems lost in thought." + why);
		send(session, false, "");
	}

	// ---- actions ----

	/** Does one requested action if the server allows it; returns the outcome the model hears next turn. */
	String act(Session session, NpcBrain.Action action) {
		if (session.character != null && session.character.handles(action.kind())) {
			return session.character.act(session, action);
		}
		DynamicNpcSpec spec = session.spec;
		ServerPlayer player = session.player;
		long today = today();
		switch (action.kind()) {
			case "offer" -> {
				DynamicNpcTrade trade = spec.trade(action.trade());
				if (trade == null) return "your offer '" + action.trade() + "' failed: you have no such trade";
				session.offers.add(trade.id());
				return null;
			}
			case "shop" -> {
				spec.trades().forEach(trade -> session.offers.add(trade.id()));
				return null;
			}
			case "give" -> {
				DynamicNpcGift gift = spec.gift(action.item());
				if (gift == null) return "you tried to give " + action.item() + " but you have none to give";
				NpcMemoryStore.Entry entry = memory.entry(session.content, player.getUUID(), today);
				int given = entry.gifts.getOrDefault(gift.item(), 0);
				int count = Math.min(Math.min(action.count(), gift.maxPerGift()), gift.perPlayerPerDay() - given);
				if (count <= 0) return "you could not give " + gift.item() + ": you already gave them enough today";
				if (!NpcItems.give(player, gift.item(), count)) return "you could not give " + gift.item();
				entry.gifts.put(gift.item(), given + count);
				memory.markDirty();
				String what = count + " " + NpcItems.stack(gift.item(), 1).getHoverName().getString();
				note(session, spec.name() + " gave you " + what + ".");
				return "you gave " + player.getScoreboardName() + " " + what;
			}
			case "quest" -> {
				NpcBrain.Quest quest = quests(session.content).stream()
						.filter(candidate -> candidate.id().equals(action.quest())).findFirst().orElse(null);
				if (quest == null) return "you tried to give quest '" + action.quest() + "' but you have no such quest";
				String state = questState(session, quest.id());
				if (!state.equals("not given")) return "quest " + quest.id() + " is already " + state;
				DynamicContentDefinition definition = DynamicContentCatalog.find(session.content);
				if (definition == null || !Progression.startQuest(player, definition, quest.id())) {
					return "quest " + quest.id() + " cannot start yet (the quests it needs are not finished)";
				}
				note(session, "New quest: " + quest.title() + ".");
				return "you gave " + player.getScoreboardName() + " your quest " + quest.id();
			}
			case "follow" -> {
				if (!spec.follow() || !(session.npc instanceof DynamicCarrierEntity carrier)) return "you cannot follow anyone";
				follow(carrier, player.getUUID());
				note(session, spec.name() + " is following you.");
				return "you are now following " + player.getScoreboardName();
			}
			case "stay" -> {
				if (!(session.npc instanceof DynamicCarrierEntity carrier)) return "you stay where you are";
				boolean wasFollowing = carrier.dynamicState().contains(FOLLOW_STATE);
				follow(carrier, null);
				if (wasFollowing) note(session, spec.name() + " stays here.");
				return "you stay where you are";
			}
			default -> {
				return null;
			}
		}
	}

	/** The player pressed accept on an offered trade. */
	public void trade(ServerPlayer player, String id) {
		Session session = byPlayer.get(player.getUUID());
		if (session == null || session.closing || !session.offers.contains(id)) return;
		DynamicNpcTrade trade = session.spec.trade(id);
		if (trade == null) return;
		NpcMemoryStore.Entry entry = memory.entry(session.content, player.getUUID(), today());
		int done = entry.trades.getOrDefault(id, 0);
		if (trade.perPlayer() > 0 && done >= trade.perPlayer()) {
			note(session, session.spec.name() + " won't make that trade again today.");
			return;
		}
		if (!NpcItems.has(player.getInventory(), trade.wants())) {
			note(session, "You need " + NpcItems.describe(trade.wants()) + ".");
			return;
		}
		for (DynamicNpcStack give : trade.gives()) {
			if (!NpcItems.exists(give.item())) {
				note(session, session.spec.name() + " no longer has " + give.item() + ".");
				return;
			}
		}
		NpcItems.take(player.getInventory(), trade.wants());
		for (DynamicNpcStack give : trade.gives()) NpcItems.give(player, give.item(), give.count());
		entry.trades.put(id, done + 1);
		memory.markDirty();
		session.lastActivity = System.currentTimeMillis();
		note(session, "Traded " + NpcItems.describe(trade.wants()) + " for " + NpcItems.describe(trade.gives()) + ".");
		session.outcomes.add(player.getScoreboardName() + " accepted your trade " + id);
		ServerLevel level = (ServerLevel) session.npc.level();
		emote(session, NpcEmote.NOD);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, session.npc.getX(), session.npc.getY()
				+ session.npc.getBbHeight() * 0.8, session.npc.getZ(), 6, 0.3, 0.3, 0.3, 0);
	}

	private void follow(DynamicCarrierEntity npc, UUID player) {
		if (player == null) {
			npc.dynamicState().remove(FOLLOW_STATE);
			followers.remove(npc.getUUID());
			npc.getNavigation().stop();
		} else {
			npc.dynamicState().setString(FOLLOW_STATE, player.toString());
			followers.put(npc.getUUID(), npc);
		}
	}

	private static UUID currentFollow(DynamicCarrierEntity npc) {
		try {
			return UUID.fromString(npc.dynamicState().getString(FOLLOW_STATE, ""));
		} catch (IllegalArgumentException invalid) {
			return null;
		}
	}

	/** An NPC loaded from disk that was following someone keeps following. */
	public void onEntityLoad(Entity entity) {
		if (entity instanceof DynamicCarrierEntity carrier && carrier.dynamicState().contains(FOLLOW_STATE)) {
			followers.put(carrier.getUUID(), carrier);
		}
	}

	private void emote(Session session, NpcEmote emote) {
		if (emote == null || emote == NpcEmote.NONE) return;
		Mob npc = session.npc;
		ServerLevel level = (ServerLevel) npc.level();
		if (npc instanceof DynamicCarrierEntity carrier) {
			carrier.dynamicState().setInt(EMOTE_STATE, emote.code());
			emoteEnds.put(npc.getUUID(), level.getGameTime() + 40);
		}
		if (session.character != null) session.character.express(level, emote);
		ParticleOptions particle = switch (emote) {
			case ANGRY -> ParticleTypes.ANGRY_VILLAGER;
			case LAUGH, CHEER -> ParticleTypes.HAPPY_VILLAGER;
			case SAD -> ParticleTypes.FALLING_WATER;
			case THINK, SURPRISED -> ParticleTypes.ENCHANT;
			case BOW, WAVE, NOD -> ParticleTypes.NOTE;
			default -> null;
		};
		if (particle != null) {
			level.sendParticles(particle, npc.getX(), npc.getY() + npc.getBbHeight() + 0.2, npc.getZ(),
					emote == NpcEmote.ANGRY ? 4 : 3, 0.25, 0.15, 0.25, 0);
		}
	}

	private void talking(Session session, int chars) {
		if (!(session.npc instanceof DynamicCarrierEntity npc)) {
			if (session.character != null) session.character.express((ServerLevel) session.npc.level(), NpcEmote.NONE);
			return;
		}
		npc.dynamicState().setInt(TALKING_STATE, 1);
		emoteEnds.merge(npc.getUUID(), ((ServerLevel) npc.level()).getGameTime() + Math.min(160, 10 + chars), Math::max);
	}

	// ---- closing ----

	/** The player closed the screen, or something ended the conversation. */
	public void closeFor(ServerPlayer player, int entityId) {
		Session session = byPlayer.get(player.getUUID());
		if (session != null && (entityId < 0 || session.npc.getId() == entityId)) close(session, "", true);
	}

	void close(Session session, String reason, boolean remember) {
		if (session.closing) return;
		session.closing = true;
		byPlayer.remove(session.player.getUUID(), session);
		if (session.character != null) session.character.closed(session.player);
		if (session.player.connection != null) send(session, true, reason);
		String conversation;
		synchronized (session) {
			conversation = session.conversation;
			session.conversation = null;
		}
		if (conversation == null) return;
		if (!remember || session.turns == 0 || config.memoryChars() == 0) {
			Thread.ofVirtual().start(() -> model.close(conversation));
			return;
		}
		UUID player = session.player.getUUID();
		String content = session.content;
		String name = session.player.getScoreboardName();
		NpcConfig used = config;
		List<String> unreported = List.copyOf(session.outcomes);
		boolean generated = session.character == null;
		Thread.ofVirtual().name("Little Chemistry NPC memory").start(() -> {
			try {
				NpcModel.Turn notes = model.send(conversation,
						NpcBrain.memoryPrompt(name, unreported, used.memoryChars()),
						Duration.ofSeconds(used.replyTimeoutSeconds()));
				notesWritten.incrementAndGet();
				notesOutputTokens.addAndGet(notes.outputTokens());
				notesContextTokens.addAndGet(notes.contextTokens());
				LOGGER.info("NPC {} wrote its notes about {} ({} output tokens, {} context tokens)", content, name,
						notes.outputTokens(), notes.contextTokens());
				String cleaned = NpcBrain.parseMemory(notes.text(), used.memoryChars());
				if (cleaned == null) {
					LOGGER.warn("NPC {} answered its notes turn about {} without notes; keeping the old ones", content,
							name);
					return;
				}
				server.execute(() -> {
					if (generated && DynamicContentCatalog.find(content) == null) return;
					memory.setNotes(content, player, cleaned, today(), System.currentTimeMillis());
					memory.save();
				});
			} catch (Exception failure) {
				LOGGER.warn("NPC {} could not write its notes about {}: {}", content, name, failure.getMessage());
			} finally {
				model.close(conversation);
			}
		});
	}

	// ---- ticking ----

	public void tick() {
		long gameTime = server.overworld().getGameTime();
		NpcSpeech.tick(gameTime);
		for (Session session : byPlayer.values()) {
			if (session.closing) continue;
			if (session.character != null) {
				session.character.hold(session.player);
				continue;
			}
			session.npc.getNavigation().stop();
			session.npc.getLookControl().setLookAt(session.player);
		}
		if (gameTime % 20 == 0) everySecond(gameTime);
		if (gameTime % 10 == 0) moveFollowers();
		if (!emoteEnds.isEmpty()) {
			for (var iterator = emoteEnds.entrySet().iterator(); iterator.hasNext(); ) {
				var end = iterator.next();
				if (gameTime < end.getValue()) continue;
				iterator.remove();
				for (ServerLevel level : server.getAllLevels()) {
					if (level.getEntity(end.getKey()) instanceof DynamicCarrierEntity npc) {
						npc.dynamicState().setInt(EMOTE_STATE, 0);
						npc.dynamicState().setInt(TALKING_STATE, 0);
						break;
					}
				}
			}
		}
	}

	private void everySecond(long gameTime) {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog != seenCatalog) {
			seenCatalog = catalog;
			Set<String> names = new HashSet<>();
			for (DynamicContentDefinition definition : catalog) {
				if (definition.type() == DynamicContentType.ENTITY && NpcDefinitions.npc(definition) != null) {
					names.add(definition.name());
				}
			}
			if (seenOnce && !catalog.isEmpty()) {
				// An NPC invention deleted while the server runs takes its memories with it.
				for (String gone : npcNames) {
					if (DynamicContentCatalog.find(gone) == null) memory.forget(gone, null);
				}
			}
			seenOnce = true;
			npcNames = names;
		}
		long now = System.currentTimeMillis();
		for (Session session : List.copyOf(byPlayer.values())) {
			if (session.closing) continue;
			DynamicNpcSpec spec;
			if (session.character != null) {
				spec = session.npc.isAlive() ? session.character.spec() : null;
			} else {
				DynamicContentDefinition definition = DynamicContentCatalog.find(session.content);
				spec = definition == null ? null : NpcDefinitions.npc(definition);
			}
			if (spec == null) {
				close(session, session.spec.name() + " is gone.", false);
				NpcSpeech.clear(session.npc);
				continue;
			}
			session.spec = spec;
			if (!session.npc.isAlive() || session.npc.isRemoved()) {
				close(session, session.spec.name() + " is gone.", true);
			} else if (session.player.isRemoved() || session.player.level() != session.npc.level()
					|| session.player.distanceToSqr(session.npc) > config.maxDistance() * config.maxDistance()) {
				close(session, "You walked away from " + session.spec.name() + ".", true);
			} else if (!session.typing && now - session.lastActivity > config.idleSeconds() * 1000L) {
				close(session, session.spec.name() + " lost interest.", true);
			}
		}
		if (gameTime % 600 == 0) memory.save();
	}

	private void moveFollowers() {
		for (var iterator = followers.entrySet().iterator(); iterator.hasNext(); ) {
			Entity entity = iterator.next().getValue();
			if (!(entity instanceof DynamicCarrierEntity npc) || npc.isRemoved()) {
				iterator.remove();
				continue;
			}
			if (spec(npc) == null || !npc.dynamicState().contains(FOLLOW_STATE)) {
				npc.dynamicState().remove(FOLLOW_STATE);
				iterator.remove();
				continue;
			}
			UUID target;
			try {
				target = UUID.fromString(npc.dynamicState().getString(FOLLOW_STATE, ""));
			} catch (IllegalArgumentException invalid) {
				npc.dynamicState().remove(FOLLOW_STATE);
				iterator.remove();
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(target);
			if (player == null || player.level() != npc.level()) {
				npc.getNavigation().stop();
				continue;
			}
			double distance = npc.distanceToSqr(player);
			if (distance > 48 * 48) {
				npc.getNavigation().stop();
			} else if (distance > 3.5 * 3.5) {
				npc.getNavigation().moveTo(player, 1.15);
			} else {
				npc.getNavigation().stop();
				npc.getLookControl().setLookAt(player);
			}
		}
	}

	public void playerLeft(ServerPlayer player) {
		Session session = byPlayer.get(player.getUUID());
		if (session != null) close(session, "", true);
	}

	/** Server stopping: every conversation ends (notes written when the daemon still answers), memory saved. */
	public void shutdown() {
		for (Session session : List.copyOf(byPlayer.values())) close(session, "", false);
		NpcSpeech.clearAll();
		memory.save();
	}

	// ---- screen ----

	private void note(Session session, String text) {
		session.add(NpcChatPayload.Line.GAME, text);
		send(session, false, "");
	}

	private void send(Session session, boolean closed, String reason) {
		ServerPlayer player = session.player;
		if (!ServerPlayNetworking.canSend(player, NpcChatPayload.TYPE)) {
			if (!closed && !session.lines.isEmpty()) {
				// A client without Little Chemistry's screen still sees game notes in chat.
				NpcChatPayload.Line last = session.lines.getLast();
				if (last.speaker() == NpcChatPayload.Line.GAME) {
					player.sendSystemMessage(net.minecraft.network.chat.Component.literal(last.text()));
				}
			}
			return;
		}
		List<NpcChatPayload.Offer> offers = new ArrayList<>();
		if (!closed) {
			for (String id : session.offers) {
				DynamicNpcTrade trade = session.spec.trade(id);
				if (trade == null) continue;
				offers.add(new NpcChatPayload.Offer(id, stacks(trade.wants()), stacks(trade.gives()),
						NpcItems.has(player.getInventory(), trade.wants())));
			}
		}
		ServerPlayNetworking.send(player, new NpcChatPayload(session.npc.getId(), session.spec.name(),
				session.spec.role(), List.copyOf(session.lines), session.typing && !closed, offers, closed,
				reason == null ? "" : reason));
	}

	private static List<ItemStack> stacks(List<DynamicNpcStack> stacks) {
		List<ItemStack> result = new ArrayList<>();
		for (DynamicNpcStack stack : stacks) {
			ItemStack item = NpcItems.stack(stack.item(), stack.count());
			if (!item.isEmpty()) {
				item.setCount(stack.count());
				result.add(item);
			}
		}
		return result;
	}

	// ---- system prompt ----

	/** Builds the session's system prompt (memory and world summary are read on the server thread). */
	void prepare(Session session) {
		String notes = memory.notes(session.content, session.player.getUUID());
		String world = session.spec.worldKnowledge() ? worldSummary(config.worldSummaryEntries()) : "";
		String extra = session.character == null ? "" : session.character.promptActions(session.player);
		session.systemPrompt = NpcBrain.systemPrompt(session.spec, quests(session.content),
				session.player.getScoreboardName(), notes, world, config.maxReplyChars(), extra);
	}

	/** The quests this NPC may hand out: its invention's quests that start from code (quest givers). */
	static List<NpcBrain.Quest> quests(String content) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(content);
		return definition == null ? List.of() : quests(definition.progression());
	}

	public static List<NpcBrain.Quest> quests(DynamicProgressionSpec progression) {
		if (progression == null) return List.of();
		List<NpcBrain.Quest> quests = new ArrayList<>();
		for (DynamicQuest quest : progression.quests()) {
			if (quest.start() == DynamicQuestStart.CODE) {
				quests.add(new NpcBrain.Quest(quest.id(), quest.title(), quest.description()));
			}
		}
		return quests;
	}

	private static String questState(Session session, String id) {
		String quest = session.content + "/" + id;
		if (Progression.isQuestComplete(session.player, quest)) return "complete";
		return Progression.isQuestActive(session.player, quest) ? "in progress" : "not given";
	}

	/** One line per invented thing (up to {@code entries}): name, kind, and the start of its description. */
	public static String worldSummary(int entries) {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		StringBuilder summary = new StringBuilder();
		int listed = 0;
		for (DynamicContentDefinition definition : catalog) {
			if (listed >= entries) break;
			String description = definition.description() == null ? "" : definition.description().strip();
			if (description.length() > 90) description = description.substring(0, 89) + "…";
			summary.append("- ").append(definition.displayName()).append(" (")
					.append(definition.type().name().toLowerCase(java.util.Locale.ROOT)).append(')');
			if (!description.isEmpty()) summary.append(": ").append(description);
			summary.append('\n');
			listed++;
		}
		return summary.toString();
	}

	private long today() {
		return Math.floorDiv(server.overworld().getOverworldClockTime(), 24000L);
	}

	// ---- admin ----

	public String stats() {
		long count = messages.get();
		long notes = notesWritten.get();
		return byPlayer.size() + " open conversations, " + count + " replies (" + failures.get() + " failed), "
				+ limits.sentLastHour(System.currentTimeMillis()) + " messages this hour; average "
				+ (count == 0 ? 0 : replyMillis.get() / count) + " ms, " + (count == 0 ? 0 : outputTokens.get() / count)
				+ " output and " + (count == 0 ? 0 : contextTokens.get() / count) + " context tokens per reply; "
				+ notes + " memory notes" + (notes == 0 ? "" : " (" + notesOutputTokens.get() / notes + " output and "
				+ notesContextTokens.get() / notes + " context tokens each)") + "; model "
				+ config.model() + " (" + config.effort() + "), " + memory.size() + " memories, " + npcNames.size()
				+ " talking NPC kinds";
	}

	public List<String> describeOpen() {
		List<String> lines = new ArrayList<>();
		for (Session session : byPlayer.values()) {
			lines.add(session.player.getScoreboardName() + " with " + session.spec.name() + " (" + session.content
					+ "): " + session.turns + " messages" + (session.typing ? ", answering" : ""));
		}
		return lines;
	}

	public boolean isTalking(ServerPlayer player) {
		return byPlayer.containsKey(player.getUUID());
	}
}
