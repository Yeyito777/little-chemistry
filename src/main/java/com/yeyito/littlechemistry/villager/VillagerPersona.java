package com.yeyito.littlechemistry.villager;

import com.yeyito.littlechemistry.npc.DynamicNpcSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A vanilla villager's talking persona, derived without a model call from what the game knows: its name (a stable
 * generated one when unnamed), profession, level, the village biome type, and a temperament picked from its UUID. The
 * same villager always gets the same character; a new profession or level changes only those parts. Pure.
 */
public final class VillagerPersona {
	public static final String[] LEVELS = {"novice", "apprentice", "journeyman", "expert", "master"};
	/** The most a quest reward of each level (index 0 = novice) may be worth, in emeralds. */
	public static final double[] LEVEL_CAPS = {6, 10, 16, 24, 32};
	public static final double UNEMPLOYED_CAP = 4;
	public static final double WANDERER_CAP = 12;

	private static final String[] TEMPERAMENTS = {
			"warm and chatty, quick to trust", "gruff but fair; respects hard work", "nervous and polite, worries a lot",
			"proud of their craft, a little vain", "dry and sardonic, secretly kind", "curious about travellers and their tales",
			"a gossip who knows everyone's business", "shrewd and thrifty, always counting emeralds",
			"dreamy and distracted, full of odd ideas", "cheerful and stubborn", "patient and wise, slow to anger",
			"restless, wants to see the world beyond the village"};
	private static final String[] GREETINGS = {"Hmm? Oh, hello there.", "Hrm. What brings you here?",
			"Ah, a visitor! Good day.", "Hm. Need something?", "Well met, traveller.", "Oh! You startled me."};
	private static final String[] RETURNING = {"Hmm! Back again, I see.", "Ah, you again. Good.",
			"Oh, it's you! Welcome back.", "Hrm. Back so soon?"};

	private static final Map<String, String> STYLE_BY_TYPE = Map.of(
			"desert", "unhurried, with sun-baked sayings about sand and water",
			"jungle", "lively and quick, full of talk about vines, parrots and rain",
			"plains", "friendly countryside talk about fields, weather and neighbours",
			"savanna", "easygoing and warm, fond of proverbs about the long grass",
			"snow", "terse and frosty at first, warm underneath; talks about the cold",
			"swamp", "slow and superstitious, mutters about bog lights and witches",
			"taiga", "plain-spoken woodsfolk talk about pines, wolves and winter stores");

	private static final Map<String, String[]> PROFESSION = Map.ofEntries(
			Map.entry("armorer", new String[]{"makes and mends armor and shields at the blast furnace",
					"iron, coal and diamonds for better armor; hates seeing a traveller without a helmet"}),
			Map.entry("butcher", new String[]{"prepares meat and stews at the smoker",
					"fresh meat, coal for the smoker, sweet berries and dried kelp"}),
			Map.entry("cartographer", new String[]{"draws maps and charts at the cartography table and knows the lands around",
					"paper, glass panes, compasses, and news of far-off places"}),
			Map.entry("cleric", new String[]{"brews and blesses at the brewing stand; knows potions and the undead",
					"rotten flesh, gold, rabbit feet, nether wart, and fewer zombies at night"}),
			Map.entry("farmer", new String[]{"tends the fields and the composter; bakes bread",
					"wheat, potatoes, carrots, beetroots, pumpkins and melons; bone meal for the crops"}),
			Map.entry("fisherman", new String[]{"fishes and smokes fish by the barrel",
					"string, coal, cod and salmon, and a good fishing rod"}),
			Map.entry("fletcher", new String[]{"makes bows, crossbows and arrows at the fletching table",
					"sticks, flint, string and feathers"}),
			Map.entry("leatherworker", new String[]{"tans leather and stitches tunics and horse gear at the cauldron",
					"leather, rabbit hide, flint and scutes"}),
			Map.entry("librarian", new String[]{"keeps books and enchantments at the lectern; has read about everything",
					"paper, books, ink and quiet"}),
			Map.entry("mason", new String[]{"cuts and fires stone and clay at the stonecutter",
					"clay, stone, granite, diorite, andesite and quartz"}),
			Map.entry("shepherd", new String[]{"keeps sheep and weaves wool, beds and banners at the loom",
					"wool of every colour, dyes and shears"}),
			Map.entry("toolsmith", new String[]{"forges pickaxes, axes, shovels and hoes at the smithing table",
					"iron, coal, flint and diamonds for good tools"}),
			Map.entry("weaponsmith", new String[]{"forges swords and axes at the grindstone",
					"iron, coal, flint and diamonds; respects anyone who keeps the village safe"}),
			Map.entry("nitwit", new String[]{"has no trade and wanders about all day; nobody trusts them with work",
					"to be left alone and to gossip"}),
			Map.entry("none", new String[]{"has no trade yet and is looking for a workstation to take up",
					"a job site block of their own and a little help"}));

	private VillagerPersona() {
	}

	/**
	 * What the game knows about one villager.
	 *
	 * @param seed        stable per villager (its UUID bits)
	 * @param customName  its name tag, or empty
	 * @param profession  vanilla profession path ("toolsmith", "none", "nitwit") or an invented profession's name
	 * @param invented    whether {@code profession} is an invented profession's display name
	 * @param level       1..5
	 * @param type        village biome type path ("taiga")
	 * @param wanderer    a wandering trader
	 * @param inventions  lines about inventions this villager has heard of
	 */
	public record Facts(long seed, String customName, String profession, boolean invented, int level, String type,
			boolean wanderer, List<String> inventions) {
	}

	public static String name(Facts facts) {
		if (facts.customName() != null && !facts.customName().isBlank()) {
			String name = facts.customName().strip();
			return name.length() <= DynamicNpcSpec.MAX_NAME ? name : name.substring(0, DynamicNpcSpec.MAX_NAME).strip();
		}
		return VillagerNames.name(facts.seed(), facts.wanderer() ? "wanderer" : facts.type());
	}

	/** "journeyman toolsmith", "wandering trader", "villager without a trade". */
	public static String job(Facts facts) {
		if (facts.wanderer()) return "wandering trader";
		if (facts.invented()) return level(facts.level()) + " " + facts.profession().toLowerCase(Locale.ROOT);
		return switch (facts.profession()) {
			case "none" -> "villager without a trade";
			case "nitwit" -> "village nitwit";
			default -> level(facts.level()) + " " + facts.profession().replace('_', ' ');
		};
	}

	/** The job shown with the name: "Toolsmith", "Wandering Trader". */
	public static String title(Facts facts) {
		if (facts.wanderer()) return "Wandering Trader";
		if (facts.invented()) return capitalize(facts.profession());
		return switch (facts.profession()) {
			case "none" -> "Villager";
			case "nitwit" -> "Nitwit";
			default -> capitalize(facts.profession().replace('_', ' '));
		};
	}

	/** The most one of this villager's quest rewards may be worth, in emeralds (0: gives no quests). */
	public static double rewardCap(Facts facts) {
		if (facts.wanderer()) return WANDERER_CAP;
		if (!facts.invented()) {
			if (facts.profession().equals("nitwit")) return 0;
			if (facts.profession().equals("none")) return UNEMPLOYED_CAP;
		}
		return LEVEL_CAPS[Math.max(1, Math.min(5, facts.level())) - 1];
	}

	public static DynamicNpcSpec spec(Facts facts) {
		String name = name(facts);
		String job = job(facts);
		String place = facts.wanderer() ? "" : " of a " + facts.type().replace('_', ' ') + " village";
		String role = trim(job + place, DynamicNpcSpec.MAX_ROLE);
		int pick = (int) Math.floorMod(facts.seed() ^ (facts.seed() >>> 29), 1_000_003L);
		String temperament = TEMPERAMENTS[pick % TEMPERAMENTS.length];
		String[] lore = facts.wanderer()
				? new String[]{"roams from village to village with two trader llamas, selling odd wares from far biomes",
						"rare goods, gossip from the road, and a safe camp for the night"}
				: PROFESSION.getOrDefault(facts.invented() ? "" : facts.profession(),
						new String[]{"works the trade of a " + facts.profession(), "materials for their craft"});
		String personality = "A Minecraft " + (facts.wanderer() ? "wandering trader" : "villager") + ", " + temperament + ".";
		String style = (facts.wanderer() ? "a traveller's patter, full of road stories"
				: STYLE_BY_TYPE.getOrDefault(facts.type(), "friendly village talk"))
				+ "; says \"hmm\" now and then like villagers do.";
		StringBuilder knowledge = new StringBuilder();
		knowledge.append(capitalize(job)).append(": ").append(lore[0]).append(". Knows vanilla Minecraft life well");
		if (!facts.wanderer()) knowledge.append(" and the ").append(facts.type().replace('_', ' ')).append(" lands around the village");
		knowledge.append('.');
		if (facts.level() >= 4 && !facts.wanderer()) knowledge.append(" Long experience; well respected in the village.");
		if (!facts.inventions().isEmpty()) {
			knowledge.append("\nNew things you have heard of in this world (use their content: id in tasks):");
			for (String line : facts.inventions()) {
				if (knowledge.length() + line.length() + 4 > DynamicNpcSpec.MAX_KNOWLEDGE) break;
				knowledge.append("\n- ").append(line);
			}
		}
		String goals = "Wants " + lore[1] + ".";
		String greeting = GREETINGS[(pick / 7) % GREETINGS.length];
		String returning = RETURNING[(pick / 11) % RETURNING.length];
		return new DynamicNpcSpec(name, role, greeting, returning, personality, trim(style, DynamicNpcSpec.MAX_STYLE),
				trim(knowledge.toString(), DynamicNpcSpec.MAX_KNOWLEDGE), trim(goals, DynamicNpcSpec.MAX_GOALS), false,
				false, List.of(), List.of());
	}

	static String level(int level) {
		return LEVELS[Math.max(1, Math.min(5, level)) - 1];
	}

	private static String capitalize(String text) {
		List<String> words = new ArrayList<>();
		for (String word : text.strip().split("\\s+")) {
			if (!word.isEmpty()) words.add(Character.toUpperCase(word.charAt(0)) + word.substring(1));
		}
		return String.join(" ", words);
	}

	private static String trim(String text, int max) {
		return text.length() <= max ? text : text.substring(0, max - 1).strip() + "…";
	}
}
