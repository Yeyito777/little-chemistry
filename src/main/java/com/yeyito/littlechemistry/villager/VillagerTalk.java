package com.yeyito.littlechemistry.villager;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemType;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.npc.DynamicNpcSpec;
import com.yeyito.littlechemistry.npc.NpcBrain;
import com.yeyito.littlechemistry.npc.NpcCharacter;
import com.yeyito.littlechemistry.npc.NpcDefinitions;
import com.yeyito.littlechemistry.npc.NpcEmote;
import com.yeyito.littlechemistry.npc.NpcServer;
import com.yeyito.littlechemistry.progression.DynamicObjective;
import com.yeyito.littlechemistry.progression.DynamicReward;
import com.yeyito.littlechemistry.progression.InventedProfessions;
import com.yeyito.littlechemistry.progression.PersonalQuest;
import com.yeyito.littlechemistry.progression.PersonalQuests;
import com.yeyito.littlechemistry.progression.ProgressionDescriptions;
import com.yeyito.littlechemistry.progression.ProgressionRefs;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vanilla villagers and wandering traders as talking characters: the Talk key (or {@code /lcnpc talk}) opens the NPC
 * chat with them, using the NPC system's model, limits, and per-character memory (one memory per villager). Each gets
 * a stable persona ({@link VillagerPersona}) that knows the inventions fitting its trade ({@link VillagerKnowledge}).
 * They can give real quests ({@code task} action, checked by {@link VillagerQuestRules}) that go into the player's
 * quest log as {@link PersonalQuest}s and are turned in by talking to the same villager again. Right-click trading
 * stays vanilla.
 */
public final class VillagerTalk {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/villagers");
	public static final String KEY_PREFIX = "villager:";
	public static final String QUEST_PREFIX = "villager/";
	private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("little-chemistry")
			.resolve("villagers.json");
	private static volatile VillagerTalkConfig config = VillagerTalkConfig.DEFAULTS;
	private static List<DynamicContentDefinition> inventionsSource;
	private static List<VillagerKnowledge.Invention> inventions = List.of();
	private static RecipeManager craftableSource;
	private static Set<Item> craftable = Set.of();

	private VillagerTalk() {
	}

	public static void register() {
		NpcCharacter.register(VillagerTalk::character);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> config = VillagerTalkConfig.load(CONFIG));
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			craftableSource = null;
			config = VillagerTalkConfig.load(CONFIG);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof AbstractVillager villager && !villager.level().isClientSide()) died(villager);
		});
	}

	public static VillagerTalkConfig config() {
		return config;
	}

	/** Whether this entity is a villager players can talk to (both sides; the server also checks its settings). */
	public static boolean talks(Entity entity) {
		if (entity instanceof Villager villager) return !villager.isBaby() && villager.isAlive();
		return entity instanceof WanderingTrader trader && trader.isAlive();
	}

	private static NpcCharacter character(Entity entity) {
		VillagerTalkConfig settings = config;
		if (!settings.enabled() || !talks(entity) || entity.level().isClientSide()) return null;
		if (entity instanceof WanderingTrader && !settings.wanderingTraders()) return null;
		return new Talker((AbstractVillager) entity);
	}

	/** A dead villager forgets everyone, and the open quests it gave to players online are dropped. */
	private static void died(AbstractVillager villager) {
		var conversations = NpcServer.active();
		String key = KEY_PREFIX + villager.getUUID();
		if (conversations != null) {
			conversations.memory().forget(key, null);
			conversations.memory().save();
		}
		MinecraftServer server = villager.level().getServer();
		if (server == null) return;
		String giverId = villager.getUUID().toString();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			for (PersonalQuests.View view : PersonalQuests.list(player)) {
				if (view.complete() || !view.personal().giverId().equals(giverId)) continue;
				PersonalQuests.remove(player, view.key());
				player.sendSystemMessage(Component.literal("Quest abandoned: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(view.personal().quest().title()).withStyle(ChatFormatting.WHITE))
						.append(Component.literal(" (" + view.personal().giver() + " died)").withStyle(ChatFormatting.GRAY)));
			}
		}
	}

	// ---- one villager ----

	static final class Talker implements NpcCharacter {
		private final AbstractVillager villager;
		private VillagerPersona.Facts facts;
		private DynamicNpcSpec spec;
		private Object factsKey;

		Talker(AbstractVillager villager) {
			this.villager = villager;
		}

		@Override
		public String key() {
			return KEY_PREFIX + villager.getUUID();
		}

		@Override
		public Mob entity() {
			return villager;
		}

		VillagerPersona.Facts facts() {
			List<VillagerKnowledge.Invention> known = inventions();
			String customName = villager.hasCustomName() && villager.getCustomName() != null
					? villager.getCustomName().getString() : "";
			String profession = "none";
			boolean invented = false;
			int level = 1;
			String type = "plains";
			boolean wanderer = !(villager instanceof Villager);
			if (villager instanceof Villager vanilla) {
				VillagerData data = vanilla.getVillagerData();
				level = data.level();
				type = data.type().unwrapKey().map(key -> key.identifier().getPath()).orElse("plains");
				Component inventedName = InventedProfessions.typeName(vanilla);
				if (inventedName != null) {
					profession = inventedName.getString();
					invented = true;
				} else {
					profession = data.profession().unwrapKey().map(key -> key.identifier().getPath()).orElse("none");
				}
			}
			Object key = List.of(customName, profession, level, type, known);
			if (facts != null && key.equals(factsKey)) return facts;
			long seed = villager.getUUID().getMostSignificantBits() ^ villager.getUUID().getLeastSignificantBits();
			List<String> heard = VillagerKnowledge.pick(known, wanderer ? "wanderer" : invented ? "" : profession, seed);
			facts = new VillagerPersona.Facts(seed, customName, profession, invented, level, type, wanderer, heard);
			factsKey = key;
			spec = null;
			return facts;
		}

		@Override
		public DynamicNpcSpec spec() {
			if (!villager.isAlive() || villager.isRemoved()) return null;
			VillagerPersona.Facts current = facts();
			if (spec == null) spec = VillagerPersona.spec(current);
			return spec;
		}

		String giverLabel() {
			VillagerPersona.Facts current = facts();
			return VillagerPersona.name(current) + " the " + VillagerPersona.title(current);
		}

		@Override
		public String promptActions(ServerPlayer player) {
			VillagerPersona.Facts current = facts();
			double cap = VillagerPersona.rewardCap(current);
			if (!config.quests() || cap <= 0) return "";
			return "- give the player a task when it fits the talk (it goes into their quest log, and you pay when they "
					+ "come back and talk to you): {\"do\":\"task\",\"title\":\"<2-5 words>\","
					+ "\"about\":\"<one sentence: why you need it>\",\"goal\":\"<collect|craft|kill|use|place|visit|trade>\","
					+ "\"target\":\"<id>\",\"count\":n,\"reward\":\"<item id>\",\"rewardCount\":n}\n"
					+ "  collect = bring you n of an item (you keep them); kill = defeat n of a creature; visit target is "
					+ "biome:<id>, structure:<id> or dimension:<id>; trade = make n villager trades (target an item or "
					+ "\"any\"). Use real Minecraft ids (minecraft:wheat, minecraft:zombie, biome:minecraft:desert) or the "
					+ "content: ids of inventions you have heard of. Pay emeralds or things that fit your trade, never more "
					+ "than the pay you can offer (given in the facts each turn). One open task per player; you are told "
					+ "when you cannot give one.";
		}

		@Override
		public void opened(Talk talk) {
			for (String title : PersonalQuests.expire(talk.player(), talk.today())) {
				talk.note("Quest expired: " + title + ".");
			}
			turnIn(talk);
		}

		@Override
		public void beforeTurn(Talk talk) {
			turnIn(talk);
		}

		/** Turns in every quest this villager gave the player whose objectives are now met. */
		private void turnIn(Talk talk) {
			ServerPlayer player = talk.player();
			String giverId = villager.getUUID().toString();
			for (PersonalQuests.View view : PersonalQuests.list(player)) {
				if (view.complete() || !view.objectivesMet() || !view.personal().giverId().equals(giverId)) continue;
				String title = view.personal().quest().title();
				if (!PersonalQuests.turnIn(player, view.key(), talk.today())) continue;
				String rewards = describe(view.personal().quest().rewards());
				talk.note("Turned in " + title + (rewards.isEmpty() ? "." : ": received " + rewards + "."));
				talk.outcome(player.getScoreboardName() + " just turned in your task '" + title + "' and you paid "
						+ "them " + (rewards.isEmpty() ? "nothing" : rewards) + "; thank them");
				if (villager instanceof Villager vanilla) {
					vanilla.getGossips().add(player.getUUID(), GossipType.MINOR_POSITIVE, 15);
				}
				ServerLevel level = (ServerLevel) villager.level();
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, villager.getX(), villager.getY() + villager.getBbHeight()
						* 0.8, villager.getZ(), 8, 0.35, 0.35, 0.35, 0);
				sound(level, true);
				LOGGER.info("{} turned in villager quest {} at {}", player.getScoreboardName(), view.key(), giverLabel());
			}
		}

		@Override
		public void facts(Talk talk, List<String> lines) {
			ServerPlayer player = talk.player();
			String giverId = villager.getUUID().toString();
			boolean mine = false;
			for (PersonalQuests.View view : PersonalQuests.list(player)) {
				if (view.complete() || !view.personal().giverId().equals(giverId)) continue;
				mine = true;
				lines.add("your open task for " + player.getScoreboardName() + ": '" + view.personal().quest().title()
						+ "' (" + progress(player, view) + ")");
			}
			String blocked = mine ? null : taskBlocked(player, talk.today());
			if (blocked != null && VillagerPersona.rewardCap(facts()) > 0 && config.quests()) {
				lines.add("you cannot give " + player.getScoreboardName() + " a new task now: " + blocked
						+ "; do not offer one");
			} else if (!mine && config.quests() && VillagerPersona.rewardCap(facts()) > 0) {
				lines.add("pay you can offer " + player.getScoreboardName() + " for a task, in emeralds or goods worth "
						+ "that: " + VillagerQuestRules.payLine(VillagerPersona.rewardCap(facts())));
			}
			if (villager instanceof Villager vanilla) {
				int reputation = vanilla.getPlayerReputation(player);
				String standing = reputation >= 30 ? "much liked in the village" : reputation >= 8 ? "liked in the village"
						: reputation <= -30 ? "feared and hated (they hurt villagers)" : reputation <= -8
						? "distrusted in the village" : "";
				if (!standing.isEmpty()) lines.add("village gossip: " + player.getScoreboardName() + " is " + standing);
			}
		}

		/** Why this villager cannot give the player a new task now, or null when it can. */
		private String taskBlocked(ServerPlayer player, long today) {
			String giverId = villager.getUUID().toString();
			int open = 0;
			int givenToday = 0;
			for (PersonalQuests.View view : PersonalQuests.list(player)) {
				boolean mine = view.personal().giverId().equals(giverId);
				if (mine && !view.complete()) return "they still have your task '" + view.personal().quest().title() + "'";
				if (!view.complete() && view.key().startsWith(QUEST_PREFIX)) open++;
				if (mine && view.personal().givenDay() == today) givenToday++;
			}
			if (open >= config.maxOpenQuests()) return "they already have " + open + " open tasks from villagers";
			if (givenToday >= config.questsPerDay()) return "you have given them enough tasks for today";
			return null;
		}

		private static String progress(ServerPlayer player, PersonalQuests.View view) {
			List<String> parts = new ArrayList<>();
			List<DynamicObjective> objectives = view.personal().quest().objectives();
			int[] counts = view.counts();
			for (int index = 0; index < objectives.size(); index++) {
				DynamicObjective objective = objectives.get(index);
				if (objective.kind() == com.yeyito.littlechemistry.progression.DynamicObjectiveKind.CUSTOM) continue;
				int have = index < counts.length ? counts[index] : 0;
				parts.add(ProgressionDescriptions.objective(objective, "") + " " + Math.min(have, objective.count()) + "/"
						+ objective.count());
			}
			return String.join(", ", parts) + (view.objectivesMet() ? "; done, ready to turn in" : "; not done yet");
		}

		@Override
		public boolean handles(String kind) {
			return kind.equals("task");
		}

		@Override
		public String act(Talk talk, NpcBrain.Action action) {
			ServerPlayer player = talk.player();
			VillagerTalkConfig settings = config;
			VillagerPersona.Facts current = facts();
			double cap = VillagerPersona.rewardCap(current);
			if (!settings.quests() || cap <= 0) return "you cannot give tasks";
			long today = talk.today();
			String blocked = taskBlocked(player, today);
			if (blocked != null) {
				talk.note("No quest given.");
				return "you could not give that task: " + blocked;
			}
			String giverId = villager.getUUID().toString();
			String questId = "task_" + Long.toString(villager.level().getGameTime(), 36);
			String giver = giverLabel();
			VillagerQuestRules.Result result = VillagerQuestRules.build(action.data(),
					new VillagerQuestRules.Giver(giver, questId, cap), new ServerWorld(villager.level().getServer()));
			if (!result.ok()) {
				LOGGER.info("Villager {} task for {} refused: {} ({})", giver, player.getScoreboardName(), result.error(),
						action.data());
				talk.note("No quest given.");
				return "you could not give that task: " + result.error() + "; you may offer a different one";
			}
			String key = QUEST_PREFIX + villager.getUUID() + "/" + questId;
			PersonalQuest personal = new PersonalQuest(result.quest(), giver, giverId, today,
					today + settings.questDays(), -1);
			if (!PersonalQuests.give(player, key, personal)) return "you could not give that task: try again in a moment";
			String rewards = describe(result.quest().rewards());
			String correction = VillagerQuestRules.correction(result.changes(), spokenObjectives(result),
					spoken(result.quest().rewards()));
			talk.say(correction);
			talk.note("New quest: " + result.quest().title() + " (reward: " + rewards + ").");
			LOGGER.info("Villager {} gave {} quest {}: {} (effort {}, reward worth {}, changes {})", giver,
					player.getScoreboardName(), key, objectives(result), VillagerQuestRules.fmt(result.effort()),
					VillagerQuestRules.fmt(result.rewardValue()), result.changes());
			return "you gave " + player.getScoreboardName() + " the task '" + result.quest().title() + "': "
					+ objectives(result) + "; reward " + rewards
					+ (correction.isEmpty() ? "" : ". Your first offer did not fit the work, so you then said aloud: \""
					+ correction + "\" Keep to these terms");
		}

		private static String objectives(VillagerQuestRules.Result result) {
			return String.join(", ", objectiveList(result));
		}

		private static List<String> spokenObjectives(VillagerQuestRules.Result result) {
			List<String> parts = new ArrayList<>();
			for (DynamicObjective objective : result.quest().objectives()) {
				var kind = objective.kind();
				if (kind == com.yeyito.littlechemistry.progression.DynamicObjectiveKind.CUSTOM) continue;
				String name;
				if (kind == com.yeyito.littlechemistry.progression.DynamicObjectiveKind.VISIT) {
					name = ProgressionDescriptions.objective(objective, "").replaceFirst("^Visit ", "")
							.replaceFirst(" \\((biome|dimension)\\)$", "");
				} else if (kind == com.yeyito.littlechemistry.progression.DynamicObjectiveKind.TRADE
						&& objective.target().equals("any")) {
					name = "any";
				} else {
					name = ProgressionRefs.displayName(objective.target(), "");
				}
				parts.add(VillagerQuestRules.spokenObjective(kind, objective.count(), name));
			}
			return parts;
		}

		private static List<String> objectiveList(VillagerQuestRules.Result result) {
			List<String> parts = new ArrayList<>();
			for (DynamicObjective objective : result.quest().objectives()) {
				if (objective.kind() != com.yeyito.littlechemistry.progression.DynamicObjectiveKind.CUSTOM) {
					parts.add(ProgressionDescriptions.objective(objective, ""));
				}
			}
			return parts;
		}

		@Override
		public void hold(ServerPlayer player) {
			if (villager instanceof Villager vanilla && !vanilla.getOffers().isEmpty()) {
				if (vanilla.getTradingPlayer() == null) vanilla.setTradingPlayer(player);
				if (vanilla.getTradingPlayer() == player) return;
			} else if (villager instanceof WanderingTrader trader && !trader.getOffers().isEmpty()) {
				if (trader.getTradingPlayer() == null) trader.setTradingPlayer(player);
				if (trader.getTradingPlayer() == player) return;
			}
			villager.getNavigation().stop();
			if (villager instanceof Villager vanilla) {
				vanilla.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				vanilla.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true));
			}
			villager.getLookControl().setLookAt(player);
		}

		@Override
		public void closed(ServerPlayer player) {
			if (villager.getTradingPlayer() == player
					&& !(player.containerMenu instanceof net.minecraft.world.inventory.MerchantMenu)) {
				villager.setTradingPlayer(null);
			}
		}

		@Override
		public void express(ServerLevel level, NpcEmote emote) {
			switch (emote) {
				case ANGRY, SAD -> {
					villager.setUnhappyCounter(40);
					sound(level, false);
				}
				case NOD, CHEER, LAUGH, BOW, WAVE -> sound(level, true);
				case NONE -> level.playSound(null, villager.getX(), villager.getY(), villager.getZ(),
						villager instanceof Villager ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.WANDERING_TRADER_AMBIENT,
						SoundSource.NEUTRAL, 0.8F, 1F);
				default -> {
				}
			}
		}

		private void sound(ServerLevel level, boolean yes) {
			SoundEvent sound = villager instanceof Villager ? yes ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO
					: yes ? SoundEvents.WANDERING_TRADER_YES : SoundEvents.WANDERING_TRADER_NO;
			level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), sound, SoundSource.NEUTRAL, 0.8F, 1F);
		}
	}

	static String spoken(List<DynamicReward> rewards) {
		List<String> parts = new ArrayList<>();
		for (DynamicReward reward : rewards) {
			parts.add(VillagerQuestRules.spoken(reward.count(), ProgressionRefs.displayName(reward.item(), "")));
		}
		return String.join(" and ", parts);
	}

	static String describe(List<DynamicReward> rewards) {
		List<String> parts = new ArrayList<>();
		for (DynamicReward reward : rewards) parts.add(reward.count() + " " + ProgressionRefs.displayName(reward.item(), ""));
		return String.join(", ", parts);
	}

	// ---- the world's inventions ----

	/** The catalog as villagers know it, rebuilt when the catalog changes. Server thread. */
	static List<VillagerKnowledge.Invention> inventions() {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog == inventionsSource) return inventions;
		List<VillagerKnowledge.Invention> list = new ArrayList<>();
		for (DynamicContentDefinition definition : catalog) {
			Set<String> tags = tags(definition);
			String kind = tags.contains("weapon") ? "weapon" : tags.contains("tool") ? "tool" : tags.contains("food")
					? "food" : definition.type() == DynamicContentType.ENTITY ? "creature" : definition.type().serializedName();
			list.add(new VillagerKnowledge.Invention("content:" + definition.name(), definition.displayName(), kind,
					definition.description(), tags));
		}
		inventions = List.copyOf(list);
		inventionsSource = catalog;
		return inventions;
	}

	static Set<String> tags(DynamicContentDefinition definition) {
		Set<String> tags = new HashSet<>();
		switch (definition.type()) {
			case ARMOR -> tags.add("armor");
			case ENTITY -> tags.add(NpcDefinitions.npc(definition) != null ? "character" : "creature");
			case BLOCK -> tags.add("block");
			default -> {
			}
		}
		var item = definition.item();
		if (item != null) {
			if (item.itemType() == DynamicItemType.FOOD || item.food() != null) tags.add("food");
			if (item.tool() == DynamicTool.SWORD) tags.add("weapon");
			else if (item.tool() != null && item.tool() != DynamicTool.NONE) tags.add("tool");
			if (item.projectileWeapon() != null) {
				tags.add("bow");
				tags.add("weapon");
			}
		}
		if (definition.workstation() != null) tags.add("workstation");
		if (definition.storage() != null) tags.add("storage");
		if (definition.fluid() != null) tags.add("fluid");
		if (definition.alchemy() != null) tags.add("potion");
		if (definition.enchantment() != null) tags.add("enchantment");
		if (definition.worldgen() != null) tags.add("worldgen");
		return tags;
	}

	// ---- what exists in this world ----

	/** {@link VillagerQuestRules.World} backed by the running server's registries and catalog. */
	static final class ServerWorld implements VillagerQuestRules.World {
		private final MinecraftServer server;

		ServerWorld(MinecraftServer server) {
			this.server = server;
		}

		@Override
		public VillagerQuestRules.Item item(String id) {
			if (id.startsWith("content:")) {
				DynamicContentDefinition definition = DynamicContentCatalog.find(id.substring("content:".length()));
				if (definition == null) definition = byDisplayName(id.substring("content:".length()));
				if (definition == null) return null;
				boolean creature = definition.type() == DynamicContentType.ENTITY;
				int stack = definition.item() == null ? 64 : Math.max(1, definition.item().maxStack());
				if (definition.type() == DynamicContentType.ARMOR) stack = 1;
				return new VillagerQuestRules.Item("content:" + definition.name(), definition.displayName(),
						definition.type() == DynamicContentType.BLOCK, stack, !creature, !creature,
						VillagerValues.invented(definition.rarityTier().ordinal()), !creature);
			}
			Identifier key = Identifier.tryParse(id);
			if (key == null) return null;
			Item item = BuiltInRegistries.ITEM.getOptional(key).orElse(Items.AIR);
			if (item == Items.AIR) return null;
			ItemStack stack = new ItemStack(item);
			boolean obtainable = VillagerValues.obtainable(key.getPath()) && !DynamicContentObjects.isCarrierItem(item)
					&& !key.getNamespace().equals(LittleChemistry.MOD_ID);
			double value = VillagerValues.vanilla(key.getPath(), stack.getRarity().ordinal(), stack.isDamageableItem());
			return new VillagerQuestRules.Item(key.toString(), stack.getHoverName().getString(),
					item instanceof BlockItem, item.getDefaultMaxStackSize(), craftable(server).contains(item), obtainable,
					value, obtainable && value < VillagerValues.PRICELESS);
		}

		private static DynamicContentDefinition byDisplayName(String name) {
			for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
				if (definition.displayName().replace(' ', '_').equalsIgnoreCase(name)) return definition;
			}
			return null;
		}

		@Override
		public VillagerQuestRules.Creature creature(String id) {
			if (id.startsWith("content:")) {
				DynamicContentDefinition definition = DynamicContentCatalog.find(id.substring("content:".length()));
				if (definition == null) definition = byDisplayName(id.substring("content:".length()));
				if (definition == null || definition.type() != DynamicContentType.ENTITY) return null;
				boolean character = NpcDefinitions.npc(definition) != null;
				return new VillagerQuestRules.Creature("content:" + definition.name(), definition.displayName(),
						character ? VillagerQuestRules.CreatureKind.NOT_A_CREATURE : VillagerQuestRules.CreatureKind.HOSTILE);
			}
			Identifier key = Identifier.tryParse(id);
			if (key == null) return null;
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
			if (type == null) return null;
			MobCategory category = type.getCategory();
			VillagerQuestRules.CreatureKind kind = category == MobCategory.MONSTER ? VillagerQuestRules.CreatureKind.HOSTILE
					: category == MobCategory.MISC ? VillagerQuestRules.CreatureKind.NOT_A_CREATURE
					: VillagerQuestRules.CreatureKind.PASSIVE;
			if (key.getNamespace().equals(LittleChemistry.MOD_ID)) kind = VillagerQuestRules.CreatureKind.NOT_A_CREATURE;
			return new VillagerQuestRules.Creature(key.toString(), type.getDescription().getString(), kind);
		}

		@Override
		public boolean biome(String id) {
			Identifier key = Identifier.tryParse(id);
			return key != null && server.registryAccess().lookupOrThrow(Registries.BIOME).containsKey(key);
		}

		@Override
		public boolean structure(String id) {
			Identifier key = Identifier.tryParse(id);
			return key != null && server.registryAccess().lookupOrThrow(Registries.STRUCTURE).containsKey(key);
		}

		@Override
		public boolean dimension(String id) {
			for (ServerLevel level : server.getAllLevels()) {
				if (level.dimension().identifier().toString().equals(id)) return true;
			}
			return false;
		}
	}

	/** Every item some recipe makes (crafting, smelting, stonecutting, smithing), cached per recipe set. */
	static Set<Item> craftable(MinecraftServer server) {
		RecipeManager recipes = server.getRecipeManager();
		if (recipes == craftableSource) return craftable;
		Set<Item> items = new HashSet<>();
		ContextMap context = SlotDisplayContext.fromLevel(server.overworld());
		for (RecipeHolder<?> holder : recipes.getRecipes()) {
			List<RecipeDisplay> displays;
			try {
				displays = holder.value().display();
			} catch (RuntimeException unsupported) {
				continue;
			}
			for (RecipeDisplay display : displays) {
				try {
					for (ItemStack stack : display.result().resolveForStacks(context)) {
						if (!stack.isEmpty()) items.add(stack.getItem());
					}
				} catch (RuntimeException unresolved) {
					// A display that cannot resolve here adds nothing.
				}
			}
		}
		craftable = Set.copyOf(items);
		craftableSource = recipes;
		LOGGER.debug("{} craftable items for villager quests", items.size());
		return craftable;
	}
}
