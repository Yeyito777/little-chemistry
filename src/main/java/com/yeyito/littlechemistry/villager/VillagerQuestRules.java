package com.yeyito.littlechemistry.villager;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.progression.DynamicObjective;
import com.yeyito.littlechemistry.progression.DynamicObjectiveKind;
import com.yeyito.littlechemistry.progression.DynamicQuest;
import com.yeyito.littlechemistry.progression.DynamicQuestStart;
import com.yeyito.littlechemistry.progression.DynamicReward;
import com.yeyito.littlechemistry.progression.PersonalQuests;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Turns a villager's {@code task} action (the model's JSON) into a real quest, or says why not. Everything the model
 * names must exist in this world (vanilla ids or {@code content:<name>} inventions, checked through {@link World}),
 * be obtainable, and be sensible for a villager's errand: no protected or boss creatures, no unobtainable items,
 * bounded counts. Rewards must be real items worth no more than the work and the villager's level allow; too-large
 * rewards are lowered, never raised. Pure apart from the {@link World} it is given, so tests drive it directly.
 */
public final class VillagerQuestRules {
	public static final int MAX_OBJECTIVES = 3;
	public static final int MAX_REWARDS = 2;
	public static final int MAX_TITLE = 40;
	public static final int MAX_ABOUT = 200;
	/** Any valid task may pay this many emeralds (up to the giver's own limit), however small. */
	public static final int ANY_TASK_PAY = 3;
	private static final double HOSTILE_EACH = 0.6;
	private static final double PASSIVE_EACH = 0.25;
	private static final double VISIT_BIOME = 2;
	private static final double VISIT_NETHER = 6;

	private static final Set<String> PROTECTED = Set.of("minecraft:player", "minecraft:villager",
			"minecraft:wandering_trader", "minecraft:iron_golem", "minecraft:snow_golem", "minecraft:allay",
			"minecraft:cat", "minecraft:wolf", "minecraft:parrot", "minecraft:zombie_villager");
	private static final Set<String> BOSSES = Set.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden",
			"minecraft:elder_guardian");
	private static final Set<String> RARE_STRUCTURES = Set.of("minecraft:ancient_city", "minecraft:stronghold",
			"minecraft:woodland_mansion", "minecraft:end_city", "minecraft:monument", "minecraft:fortress",
			"minecraft:bastion_remnant", "minecraft:trial_chambers", "minecraft:trail_ruins", "minecraft:jungle_pyramid",
			"minecraft:desert_pyramid", "minecraft:igloo", "minecraft:mineshaft_mesa", "minecraft:ocean_ruin_warm");
	private static final Set<String> RARE_BIOMES = Set.of("minecraft:mushroom_fields", "minecraft:ice_spikes",
			"minecraft:badlands", "minecraft:eroded_badlands", "minecraft:wooded_badlands", "minecraft:bamboo_jungle",
			"minecraft:cherry_grove", "minecraft:deep_dark", "minecraft:mangrove_swamp", "minecraft:pale_garden",
			"minecraft:sunflower_plains", "minecraft:flower_forest", "minecraft:jagged_peaks", "minecraft:lush_caves");

	private VillagerQuestRules() {
	}

	/** What the game knows about the names a quest uses. Ids arrive normalized ({@code minecraft:x} or {@code content:x}). */
	public interface World {
		/** The item, or null when no such item exists in this world. */
		Item item(String id);

		/** The creature, or null when no such entity exists. */
		Creature creature(String id);

		boolean biome(String id);

		boolean structure(String id);

		boolean dimension(String id);
	}

	/**
	 * @param id         normalized reference ({@code minecraft:wheat}, {@code content:stone_greatpick})
	 * @param name       display name
	 * @param block      whether it can be placed
	 * @param maxStack   its stack size
	 * @param craftable  whether a recipe makes it
	 * @param obtainable whether survival players can get it at all
	 * @param value      worth of one in emeralds
	 * @param reward     whether it may be handed out (false for creature spawners, for example)
	 */
	public record Item(String id, String name, boolean block, int maxStack, boolean craftable, boolean obtainable,
			double value, boolean reward) {
	}

	public enum CreatureKind {
		HOSTILE, PASSIVE, NOT_A_CREATURE
	}

	public record Creature(String id, String name, CreatureKind kind) {
	}

	/**
	 * Who gives the quest.
	 *
	 * @param giver     shown name ("Alma the Toolsmith")
	 * @param questId   the quest id to use
	 * @param levelCap  most a reward of this villager may be worth, in emeralds
	 */
	public record Giver(String giver, String questId, double levelCap) {
	}

	/** A built quest with its reward worth, the effort it asks, and notes on what was changed; or an error. */
	public record Result(DynamicQuest quest, double rewardValue, double effort, List<String> changes, String error) {
		public boolean ok() {
			return quest != null;
		}

		static Result error(String why) {
			return new Result(null, 0, 0, List.of(), why);
		}
	}

	/** The most a quest of this effort may pay, in emeralds, for a giver who may give at most {@code levelCap}. */
	public static double rewardCap(double effort, double levelCap) {
		return Math.min(levelCap, Math.max(ANY_TASK_PAY, Math.floor(2 + 1.5 * effort)));
	}

	/**
	 * The pay a giver who may give at most {@code levelCap} can offer, as the model hears it each turn: the exact amount
	 * any task may pay, worked examples of bigger ones from the same rule, and the giver's own limit.
	 */
	public static String payLine(double levelCap) {
		double any = rewardCap(0, levelCap);
		if (any >= levelCap) return "up to " + fmt(levelCap) + " emeralds for any task";
		return "up to " + fmt(any) + " emeralds for any task; more only for harder work (defeating 8 zombies: "
				+ fmt(rewardCap(8 * HOSTILE_EACH, levelCap)) + ", a trip to another biome: "
				+ fmt(rewardCap(VISIT_BIOME, levelCap)) + ", to the Nether: " + fmt(rewardCap(VISIT_NETHER, levelCap))
				+ ", goods: about 2 + 1.5x their worth); never more than " + fmt(levelCap);
	}

	public static Result build(JsonObject task, Giver giver, World world) {
		if (task == null) return Result.error("the task is empty");
		if (giver.levelCap() <= 0) return Result.error("you cannot give tasks");
		List<String> changes = new ArrayList<>();
		List<JsonObject> goals = new ArrayList<>();
		if (task.get("goals") instanceof JsonArray array) {
			for (JsonElement element : array) if (element instanceof JsonObject goal) goals.add(goal);
		} else if (task.get("objectives") instanceof JsonArray array) {
			for (JsonElement element : array) if (element instanceof JsonObject goal) goals.add(goal);
		}
		if (goals.isEmpty()) goals.add(task);
		if (goals.size() > MAX_OBJECTIVES) return Result.error("a task has at most " + MAX_OBJECTIVES + " goals");
		List<DynamicObjective> objectives = new ArrayList<>();
		double effort = 0;
		String icon = null;
		for (JsonObject goal : goals) {
			Objective built = objective(goal, world, changes);
			if (built.error() != null) return Result.error(built.error());
			objectives.add(built.objective());
			effort += built.effort();
			if (icon == null && built.icon() != null) icon = built.icon();
		}
		double cap = rewardCap(effort, giver.levelCap());
		List<JsonObject> rewardJson = new ArrayList<>();
		if (task.get("rewards") instanceof JsonArray array) {
			for (JsonElement element : array) if (element instanceof JsonObject reward) rewardJson.add(reward);
		} else if (string(task, "reward") != null) {
			JsonObject single = new JsonObject();
			single.addProperty("item", string(task, "reward"));
			single.add("count", task.has("rewardCount") ? task.get("rewardCount") : task.get("reward_count"));
			rewardJson.add(single);
		}
		if (rewardJson.size() > MAX_REWARDS) return Result.error("a task pays at most " + MAX_REWARDS + " kinds of reward");
		List<DynamicReward> rewards = new ArrayList<>();
		double value = 0;
		for (JsonObject json : rewardJson) {
			String raw = string(json, "item");
			if (raw == null) raw = string(json, "id");
			Item item = raw == null ? null : world.item(normalize(raw));
			if (item == null) return Result.error("reward '" + raw + "' is not an item in this world");
			if (!item.obtainable() || !item.reward()) return Result.error("you cannot give " + item.name());
			int count = Math.max(1, Math.min(64 * MAX_REWARDS, number(json, "count", 1)));
			double left = cap - value;
			if (item.value() > left + 1e-9) {
				return Result.error(item.name() + " is worth more than this task can pay (about " + fmt(cap)
						+ " emeralds at most; emeralds always work)");
			}
			if (item.value() * count > left + 1e-9) {
				int afford = (int) Math.floor((left + 1e-9) / item.value());
				changes.add("reward lowered to " + afford + " " + item.name() + " (task worth about " + fmt(cap) + " emeralds)");
				count = afford;
			}
			count = Math.min(count, Math.max(1, item.maxStack()) * 9);
			rewards.add(DynamicReward.of(item.id(), count));
			value += item.value() * count;
		}
		if (rewards.isEmpty()) {
			int emeralds = (int) Math.max(1, Math.round(Math.min(cap, 1 + effort)));
			rewards.add(DynamicReward.of("minecraft:emerald", emeralds));
			value = emeralds;
			changes.add("reward set to " + emeralds + " emeralds");
		}
		String title = clean(string(task, "title"), MAX_TITLE);
		if (title.isEmpty()) title = clean(objectiveTitle(objectives.getFirst(), world), MAX_TITLE);
		String about = clean(string(task, "about") != null ? string(task, "about") : string(task, "description"), MAX_ABOUT);
		boolean delivery = objectives.stream().anyMatch(objective -> objective.kind() == DynamicObjectiveKind.OBTAIN);
		objectives.add(DynamicObjective.custom(PersonalQuests.RETURN, 1).withLabel(clean("Return to " + giver.giver(), 60)));
		int xp = (int) Math.min(40, Math.round(effort * 2));
		if (icon == null) icon = rewards.getFirst().item();
		DynamicQuest quest = new DynamicQuest(giver.questId(), title, about, icon, objectives, List.of(),
				DynamicQuestStart.CODE, rewards, xp, "", delivery);
		return new Result(quest, value, effort, List.copyOf(changes), null);
	}

	/**
	 * What the giver says aloud, in its own voice, when the terms it offered had to change (a count or a reward lowered,
	 * or no reward named), so the player hears the real terms from it; "" when nothing changed.
	 *
	 * @param parts   the final objectives, spoken ({@link #spokenObjective})
	 * @param rewards the final rewards, spoken ("2 Emeralds")
	 */
	public static String correction(List<String> changes, List<String> parts, String rewards) {
		if (changes.isEmpty() || parts.isEmpty()) return "";
		String work = parts.size() == 1 ? parts.getFirst()
				: String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.getLast();
		if (changes.stream().anyMatch(change -> change.startsWith("reward lowered"))) {
			return "Hm, let me be fair about it: " + work + ", and I can pay " + rewards + " for that.";
		}
		if (changes.stream().anyMatch(change -> change.startsWith("reward set"))) {
			return "So: " + work + ", and I'll pay you " + rewards + ".";
		}
		return "Let me put it plainly: " + work + ", and I'll pay " + rewards + ".";
	}

	/** One objective as the giver says it: "bring me 16 Coal", "defeat 8 Zombies", "go to Desert". */
	public static String spokenObjective(DynamicObjectiveKind kind, int count, String name) {
		return switch (kind) {
			case OBTAIN -> "bring me " + spoken(count, name);
			case CRAFT -> "craft " + spoken(count, name);
			case KILL -> "defeat " + spoken(count, name);
			case PLACE -> "place " + spoken(count, name);
			case USE -> "use " + name + (count == 1 ? "" : " " + count + " times");
			case TRADE -> name.isEmpty() || name.equalsIgnoreCase("any") ? "make " + spoken(count, "trade")
					: "trade for " + spoken(count, name);
			case VISIT -> "go to " + name;
			case CUSTOM -> name;
		};
	}

	/** "2 Emeralds", "1 Bread", "3 Glass": a count and a name as spoken. */
	public static String spoken(int count, String name) {
		if (count == 1 || name.isEmpty()) return count + " " + name;
		String lower = name.toLowerCase(Locale.ROOT);
		String last = lower.substring(lower.lastIndexOf(' ') + 1);
		boolean plural = lower.endsWith("s") || lower.endsWith("x") || lower.endsWith("sh") || lower.endsWith("ch")
				|| MASS_NOUNS.contains(last);
		return count + " " + name + (plural ? "" : "s");
	}

	/** Names that stay singular after a count: "20 Wheat", "16 Coal". */
	private static final Set<String> MASS_NOUNS = Set.of("wheat", "bread", "coal", "sand", "dirt", "gravel", "wool",
			"clay", "redstone", "glowstone", "string", "leather", "flint", "gunpowder", "sugar", "beef", "mutton", "cod",
			"salmon", "kelp", "bamboo", "dust", "meal", "honey", "netherrack", "obsidian", "cobblestone", "stone",
			"deepslate", "copper", "iron", "gold", "lapis", "quartz", "fish", "sheep", "deer", "cobweb", "paper",
			"wood", "moss", "mud", "snow", "ice", "milk", "water", "lava");

	private record Objective(DynamicObjective objective, double effort, String icon, String error) {
		static Objective error(String why) {
			return new Objective(null, 0, null, why);
		}
	}

	private static Objective objective(JsonObject goal, World world, List<String> changes) {
		String kindText = string(goal, "goal");
		if (kindText == null) kindText = string(goal, "kind");
		if (kindText == null) kindText = string(goal, "type");
		DynamicObjectiveKind kind = kind(kindText);
		if (kind == null) {
			return Objective.error("goal '" + kindText + "' is not one of collect, craft, kill, use, place, visit, trade");
		}
		String rawTarget = string(goal, "target");
		if (rawTarget == null) rawTarget = string(goal, "item");
		if (rawTarget == null) rawTarget = string(goal, "id");
		if (rawTarget == null || rawTarget.isBlank()) return Objective.error("the goal needs a target");
		int asked = number(goal, "count", 1);
		switch (kind) {
			case VISIT -> {
				String target = visitTarget(rawTarget.strip().toLowerCase(Locale.ROOT), world);
				if (target == null) return Objective.error("'" + rawTarget + "' is not a biome, structure, or dimension of this world");
				if (target.equals("dimension:minecraft:overworld")) return Objective.error("the player is already in the overworld");
				String id = target.substring(target.indexOf(':') + 1);
				double effort = target.startsWith("dimension:") ? id.equals("minecraft:the_end") ? 12 : VISIT_NETHER
						: target.startsWith("structure:") ? RARE_STRUCTURES.contains(id) ? 8
						: id.startsWith("minecraft:village") ? 1 : 3 : RARE_BIOMES.contains(id) ? 4 : VISIT_BIOME;
				return new Objective(new DynamicObjective(DynamicObjectiveKind.VISIT, target, 1, ""), effort, null, null);
			}
			case KILL -> {
				Creature creature = world.creature(normalize(rawTarget));
				if (creature == null) return Objective.error("'" + rawTarget + "' is not a creature in this world");
				if (PROTECTED.contains(creature.id())) return Objective.error("you would never ask anyone to kill a " + creature.name());
				if (BOSSES.contains(creature.id())) return Objective.error(creature.name() + " is far beyond a village errand");
				if (creature.kind() == CreatureKind.NOT_A_CREATURE) return Objective.error(creature.name() + " cannot be killed");
				int count = clampCount(asked, 16, creature.name(), changes);
				double each = creature.kind() == CreatureKind.HOSTILE ? HOSTILE_EACH : PASSIVE_EACH;
				return new Objective(DynamicObjective.kill(creature.id(), count), count * each, null, null);
			}
			case TRADE -> {
				int count = clampCount(asked, 8, "trades", changes);
				if (rawTarget.strip().equalsIgnoreCase("any")) {
					return new Objective(DynamicObjective.trade("any", count), count * 0.5, "minecraft:emerald", null);
				}
				Item item = world.item(normalize(rawTarget));
				if (item == null) return Objective.error("'" + rawTarget + "' is not an item in this world");
				if (!item.obtainable()) return Objective.error(item.name() + " cannot be traded for");
				return new Objective(DynamicObjective.trade(item.id(), count), count * 0.5, item.id(), null);
			}
			default -> {
				Item item = world.item(normalize(rawTarget));
				if (item == null) return Objective.error("'" + rawTarget + "' is not an item in this world");
				if (!item.obtainable()) return Objective.error("no one can get " + item.name());
				int stack = Math.max(1, item.maxStack());
				return switch (kind) {
					case OBTAIN -> {
						int count = clampCount(asked, stack == 1 ? 3 : stack < 64 ? 16 : 64, item.name(), changes);
						yield new Objective(DynamicObjective.obtain(item.id(), count), count * Math.max(0.02, item.value()),
								item.id(), null);
					}
					case CRAFT -> {
						if (!item.craftable()) yield Objective.error(item.name() + " cannot be crafted; ask them to collect it instead");
						int count = clampCount(asked, stack == 1 ? 2 : 16, item.name(), changes);
						yield new Objective(DynamicObjective.craft(item.id(), count), count * Math.max(0.1, item.value()),
								item.id(), null);
					}
					case PLACE -> {
						if (!item.block()) yield Objective.error(item.name() + " is not a block that can be placed");
						int count = clampCount(asked, 64, item.name(), changes);
						yield new Objective(DynamicObjective.place(item.id(), count), count * Math.max(0.05, item.value()),
								item.id(), null);
					}
					default -> {
						int count = clampCount(asked, 32, item.name(), changes);
						yield new Objective(DynamicObjective.use(item.id(), count), count * 0.1, item.id(), null);
					}
				};
			}
		}
	}

	private static int clampCount(int asked, int max, String what, List<String> changes) {
		if (asked > max) {
			changes.add("count of " + what + " lowered to " + max);
			return max;
		}
		return Math.max(1, asked);
	}

	static DynamicObjectiveKind kind(String text) {
		if (text == null) return null;
		return switch (text.strip().toLowerCase(Locale.ROOT)) {
			case "collect", "obtain", "bring", "deliver", "gather", "fetch" -> DynamicObjectiveKind.OBTAIN;
			case "craft", "make", "cook", "smelt" -> DynamicObjectiveKind.CRAFT;
			case "kill", "defeat", "hunt", "slay" -> DynamicObjectiveKind.KILL;
			case "use" -> DynamicObjectiveKind.USE;
			case "place", "build" -> DynamicObjectiveKind.PLACE;
			case "visit", "explore", "find", "go" -> DynamicObjectiveKind.VISIT;
			case "trade" -> DynamicObjectiveKind.TRADE;
			default -> null;
		};
	}

	/** {@code wheat} -> {@code minecraft:wheat}; {@code content:x} and namespaced ids stay. */
	public static String normalize(String raw) {
		String text = raw.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
		if (text.startsWith("#")) return text;
		return text.contains(":") ? text : "minecraft:" + text;
	}

	/** A visit target with its scope ({@code biome:minecraft:desert}), guessing the scope when it is missing. */
	static String visitTarget(String raw, World world) {
		String text = raw.replace(' ', '_');
		for (String scope : List.of("biome", "structure", "dimension")) {
			if (text.startsWith(scope + ":")) {
				String id = dimensionAlias(normalize(text.substring(scope.length() + 1)));
				boolean exists = switch (scope) {
					case "biome" -> world.biome(id);
					case "structure" -> world.structure(id);
					default -> world.dimension(id);
				};
				return exists ? scope + ":" + id : null;
			}
		}
		String id = dimensionAlias(normalize(text));
		if (world.dimension(id)) return "dimension:" + id;
		if (world.biome(id)) return "biome:" + id;
		if (world.structure(id)) return "structure:" + id;
		return null;
	}

	private static String dimensionAlias(String id) {
		return switch (id) {
			case "minecraft:nether" -> "minecraft:the_nether";
			case "minecraft:end" -> "minecraft:the_end";
			default -> id;
		};
	}

	private static String objectiveTitle(DynamicObjective objective, World world) {
		Item item = objective.kind() == DynamicObjectiveKind.KILL || objective.kind() == DynamicObjectiveKind.VISIT
				? null : world.item(objective.target());
		String name = item != null ? item.name() : objective.target();
		return switch (objective.kind()) {
			case OBTAIN -> "Bring " + name;
			case CRAFT -> "Craft " + name;
			case KILL -> {
				Creature creature = world.creature(objective.target());
				yield "Hunt " + (creature == null ? name : creature.name());
			}
			case VISIT -> "A Journey";
			case TRADE -> "Trading";
			default -> "An Errand";
		};
	}

	private static String clean(String text, int max) {
		if (text == null) return "";
		String cleaned = text.replaceAll("§.?", "").replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").strip();
		return cleaned.length() <= max ? cleaned : cleaned.substring(0, max - 1).strip() + "…";
	}

	private static String string(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}

	private static int number(JsonObject json, String key, int fallback) {
		JsonElement value = json.get(key);
		if (value == null || !value.isJsonPrimitive()) return fallback;
		try {
			double number = value.getAsDouble();
			if (Double.isNaN(number)) return fallback;
			return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(number)));
		} catch (RuntimeException notNumber) {
			return fallback;
		}
	}

	static String fmt(double value) {
		return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.1f", value);
	}
}
