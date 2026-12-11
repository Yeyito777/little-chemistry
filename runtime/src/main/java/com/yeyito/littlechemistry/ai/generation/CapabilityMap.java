package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The one map of optional capabilities: when each applies (the API index's lines), the plain words a player's request
 * uses for it (the `contract` tool names the contracts a request most likely needs), and the source marker that shows a
 * result already uses it (`preview` points out a likely capability that is still unused).
 *
 * <p>Players type short plain requests ("mana staff that shoots fireballs"), so the model must connect those words to
 * a capability it has never been told about in the prompt. Triggers are whole words (a trailing plural "s" is ignored)
 * chosen to be precise: a word that also names everyday ingredients (redstone, light, iron) is left out.</p>
 */
final class CapabilityMap {
	/** One optional contract. {@code kinds} are the result kinds it commonly suits; empty means none by default. */
	record Capability(String contract, String when, Set<String> triggers, Pattern used, Set<String> kinds) {
		String path() {
			return "reference/contracts/" + contract;
		}
	}

	private static final List<Capability> CAPABILITIES = List.of(
			of("abilities.md", "an active power on a key (cast, shoot, dash, thrust, breathe fire), cooldowns, a mana meter, HUD", "staff wand spell cast caster fireball firebolt mana magic magical "
					+ "sorcerer wizard dash blink jetpack thruster ability power superpower cooldown",
					"DynamicAbilitySpec|\\.abilities\\(", "armor"),
			of("sounds.md", "its own synthesized sounds where a vanilla one would sound borrowed: a coilgun's charge and "
					+ "crack, an electric blade's zap, a machine's hum, instruments, music, engines, creature calls",
					"music musical song radio jukebox instrument kazoo flute guitar drum horn bell whistle trumpet violin "
							+ "harp piano ocarina melody speaker siren alarm engine chime roar sing singing boombox "
							+ "gun coilgun railgun blaster cannon motor grinder buzz buzzing hum humming whir electric "
							+ "induction galvanic tesla",
					"DynamicSound\\.fromJson|\\.sounds\\(", "entity"),
			of("effects.md", "a status effect or potion vanilla lacks (food, drink, gas, poison, curse)",
					"potion elixir tonic brew poison venom curse cursed sickness plague toxin frostbite infection gas",
					"DynamicEffectSpec|DynamicPotionSpec", ""),
			of("modifiers.md", "named modifiers (Vampiric, Sharp, Glassy) on mobs, players, or items, and rule-based "
					+ "effects: runes, curses, blessings, enchant-like imbuing, spells that change a target",
					"modifier rune runic imbue imbued infuse infusion essence blessing blessed curse cursed hex jinx "
							+ "vampiric lifesteal elite affix reforge reroll",
					"DynamicModifierSpec|Modifiers\\.apply|\\.withRule\\(", ""),
			of("players.md", "changes its user's body: pose, wings, tail, transformation, size, flight, gliding",
					"wing winged tail halo transform transformation morph shapeshift disguise shrink shrinking glider "
							+ "gliding jetpack flight flying werewolf costume",
					"DynamicPlayerForms?\\b|\\.playerForm\\(", ""),
			of("screens.md", "a GUI (control panel, terminal, computer), text or pictures in the world, a readable book",
					"panel terminal computer console monitor screen display hologram keypad interface book journal diary "
							+ "lore manual guide notebook ledger letter newspaper scroll sign billboard",
					"DynamicScreenSpec|DynamicBook\\b|DynamicDisplay\\b|\\.screens\\(", ""),
			of("screen-fx.md", "light it casts while carried (a magma pick, a lantern sword); camera shake, flash, zoom, "
					+ "tint, visor overlay, blur, fog",
					"lantern torch flashlight lamp flashbang stun grenade goggles visor binoculars spyglass telescope "
							+ "scope zoom vision blind blinding dizzy earthquake magma molten lava searing blazing "
							+ "incandescent radiant luminous",
					"DynamicFxSpec|DynamicLightSpec|DynamicScreenFx|DynamicScreenEffect", ""),
			of("renderfx.md", "glowing parts, animated textures, beams, lasers, arcs, ropes, chains, trails",
					"glow glowing neon laser beam ray lightning tesla arc zap rope grappling grapple tether chain trail "
							+ "rune runic pulsing shimmering",
					"DynamicRenderFx|DynamicBeams\\b|DynamicGlowLayer|DynamicBeamStyle", ""),
			of("creatures.md", "a mob that is a pet, mount, breedable animal, or boss, or moves its own way",
					"pet tame tamable companion familiar mount rideable ride steed saddle breed breedable baby boss dragon "
							+ "wyvern minion",
					"DynamicTamingSpec|DynamicBreedingSpec|DynamicMountSpec|DynamicBossSpec|DynamicMovementStyle", "entity"),
			of("npc.md", "a character players talk to (merchant, smith, sage, guard, ghost)",
					"talk talking chat chatty speak speaking npc shopkeeper merchant blacksmith smith hermit oracle sage "
							+ "ghost innkeeper bartender butler mentor storyteller gossip riddle",
					"DynamicNpcSpec|\\.npc\\(", ""),
			of("worldgen.md", "found in nature: ores, wild plants and saplings, mushrooms, crystals, ruins, shrines, "
					+ "wild spawns",
					"ore mineral vein deposit geode mushroom fungus flower herb plant sapling berry bush grow "
							+ "grows growing wild ruin shrine temple nest fossil meteorite",
					"DynamicWorldgenSpec", ""),
			of("dimension.md", "a way into another world: portal, gate, key, rift, pocket realm",
					"portal realm dimension gate gateway rift otherworld",
					"DynamicDimensionSpec", ""),
			of("atmosphere.md", "how a realm sounds and looks as a whole: drones, distant noises, fog, darkness, silence",
					"eerie haunted haunting creepy ominous liminal dread hum humming drone whisper whispers foggy misty "
							+ "gloomy abyss nightmare ambience atmosphere soundscape",
					"DynamicAtmosphere|withAtmosphere", ""),
			of("levelgen.md", "a realm your code builds: endless rooms, mazes, game levels", "maze labyrinth backroom backrooms catacomb catacombs corridor hallway liminal poolroom "
							+ "poolrooms dungeon megastructure endless infinite", "LevelGenerator\\b|DynamicRealmTerrain\\.generated",
					""),
			of("weather.md", "weather or the sky: rain, storms, snow, meteors, aurora, moons, eclipses",
					"weather rain storm snow blizzard thunder cloud meteor comet aurora moon eclipse sky tornado hail "
							+ "sandstorm",
					"DynamicWeatherSpec", ""),
			of("progression.md", "trade goods, coins, treasure/loot (chests, fishing, mobs), villager jobs, advancements",
					"coin doubloon currency treasure loot trade trader merchant shop villager trophy medal relic fishing lucky",
					"DynamicProgressionSpec|\\.progression\\(", ""),
			of("quests.md", "quests and quest chains (quest givers, bounties)",
					"quest questline bounty errand",
					"DynamicQuest|\\.quest\\(|\\b(start|complete)Quest\\(|\\bisQuest(Active|Complete)\\(|\\bopenQuestLog\\(", ""),
			of("traits.md", "properties other inventions react to (magnetic, hot, fuel, toxic); wireless "
					+ "redstone, sensors", "magnet magnetic wireless remote sensor detector radioactive uranium toxic "
							+ "conductive heater",
					"DynamicTraits\\b", ""),
			of("transport.md", "energy, fluids, or items moving between blocks: cables, pipes, pumps, generators, batteries",
					"pipe pump cable conveyor generator battery dynamo solar duct tube turbine",
					"DynamicTransportSpec|\\.transport\\(", ""),
			of("plain-blocks.md", "walls, tiles, lights placed by the thousand; flicker",
					"wall wallpaper carpet tile tiling ceiling floor flooring brick plank panel drywall plaster concrete "
							+ "fluorescent fixture linoleum terrazzo parquet masonry cobble paving pavement flicker flickering",
					"withPlain|DynamicPlainBlock", "block"),
			of("connections.md", "a block joining its neighbours: pipes, fences, railings, walls, cables",
					"pipe fence railing rail wall hedge cable tube duct conveyor",
					"DynamicBlockConnections|\\.connections\\(", ""),
			of("block-rig.md", "a block with moving parts: wheels, fans, gears, lids, pistons, clock hands",
					"windmill waterwheel wheel fan gear turbine clock pendulum piston propeller crank mill spinning "
							+ "rotating",
					"blockRig|\\.withRig\\(", ""),
			of("art.md", "a painting, banner or shield pattern, or a detailed 32/64 px icon",
					"painting portrait canvas picture mural tapestry banner poster emblem crest sigil",
					"DynamicPaintingSpec|DynamicBannerPatternSpec|\\.painting\\(|\\.bannerPattern\\(", ""),
			of("held-model.md", "a 3D model in hand (a drill whose bit spins)",
					"drill chainsaw blaster gun rifle watch",
					"\\.heldModel\\(", ""),
			of("cube.md", "checking a model's faces, uvs and texture style with the cube tool", "",
					"preview/cube", ""),
			of("particles.md", "particle artwork of its own", "sparkle sparkling confetti ember", "\\.particles\\(", ""),
			of("live.md", "changes the game beyond its own callbacks: hook any Minecraft method",
					"gravity", "LiveFeature\\b", ""));

	private static final Pattern WORD = Pattern.compile("[a-z]+");
	/**
	 * Contracts another contract already points to (atmosphere.md from dimension.md, modifiers.md from effects.md): routed
	 * by words, no index line.
	 */
	private static final Set<String> UNINDEXED = Set.of("atmosphere.md", "cube.md", "modifiers.md");

	private CapabilityMap() {
	}

	private static Capability of(String contract, String when, String triggers, String used, String kinds) {
		return new Capability(contract, when, Set.of(triggers.split(" ")), Pattern.compile(used),
				kinds.isEmpty() ? Set.of() : Set.of(kinds.split(" ")));
	}

	/** Whether a contract ({@code atmosphere.md}) is reached from another contract instead of the index. */
	static boolean unindexed(String contract) {
		return UNINDEXED.contains(contract);
	}

	static List<Capability> capabilities() {
		return CAPABILITIES;
	}

	/** The API index lines: one per optional contract, saying when it applies. */
	static String indexLines() {
		StringBuilder lines = new StringBuilder();
		for (Capability capability : CAPABILITIES) {
			if (UNINDEXED.contains(capability.contract())) continue;
			lines.append("- `").append(capability.contract()).append("`: ").append(capability.when()).append('\n');
		}
		return lines.toString();
	}

	/** Optional contracts this request's own words point to, with the words that matched, most matches first. */
	static Map<Capability, List<String>> matches(String requestText) {
		Set<String> words = words(requestText);
		Map<Capability, List<String>> matched = new LinkedHashMap<>();
		for (Capability capability : CAPABILITIES) {
			List<String> hits = new ArrayList<>();
			for (String word : words) {
				if (capability.triggers().contains(word)) hits.add(word);
			}
			if (!hits.isEmpty()) matched.put(capability, hits);
		}
		List<Map.Entry<Capability, List<String>>> sorted = new ArrayList<>(matched.entrySet());
		sorted.sort((a, b) -> b.getValue().size() - a.getValue().size());
		Map<Capability, List<String>> ordered = new LinkedHashMap<>();
		for (Map.Entry<Capability, List<String>> entry : sorted) ordered.put(entry.getKey(), entry.getValue());
		return ordered;
	}

	/**
	 * The routing note the `contract` tool returns: the optional contracts the request's words point to, then those a
	 * result of this kind commonly uses. Null when nothing matches.
	 */
	static String routing(String requestText, String kind) {
		return routing(requestText, kind, contract -> true);
	}

	/** As above, naming only the contracts {@code offered} accepts (a host's capabilities). */
	static String routing(String requestText, String kind, java.util.function.Predicate<String> offered) {
		Map<Capability, List<String>> matched = matches(requestText);
		matched.keySet().removeIf(capability -> !offered.test(capability.contract()));
		List<String> parts = new ArrayList<>();
		for (Map.Entry<Capability, List<String>> entry : matched.entrySet()) {
			if (parts.size() == 5) break;
			parts.add("`" + entry.getKey().path() + "` (" + String.join(", ", entry.getValue()) + ": "
					+ entry.getKey().when() + ")");
		}
		List<String> byKind = new ArrayList<>();
		for (Capability capability : CAPABILITIES) {
			if (capability.kinds().contains(kind) && !matched.containsKey(capability) && offered.test(capability.contract())) {
				byKind.add("`" + capability.path() + "` (" + capability.when() + ")");
			}
		}
		if (parts.isEmpty() && byKind.isEmpty()) return null;
		StringBuilder note = new StringBuilder();
		if (!parts.isEmpty()) {
			note.append("This request's words point to optional contracts: ").append(String.join("; ", parts))
					.append(". Read each that fits the concept before writing code.");
		}
		if (!byKind.isEmpty()) {
			if (!note.isEmpty()) note.append(' ');
			note.append("A").append(kind.startsWith("a") || kind.startsWith("e") ? "n " : " ").append(kind)
					.append(" often also uses: ").append(String.join("; ", byKind)).append('.');
		}
		return note.toString();
	}

	/**
	 * For `preview`: capabilities the result's own words (see {@link #resultText}) point to that its source never uses.
	 * Null when none.
	 * Only words that name the capability outright count, so a hint stays rare and specific.
	 */
	static String unusedHint(String requestText, String sources) {
		return unusedHint(requestText, sources, contract -> true);
	}

	static String unusedHint(String requestText, String sources, java.util.function.Predicate<String> offered) {
		List<String> unused = new ArrayList<>();
		for (Map.Entry<Capability, List<String>> entry : matches(requestText).entrySet()) {
			Capability capability = entry.getKey();
			if (capability.contract().equals("live.md") || capability.used().matcher(sources).find()
					|| !offered.test(capability.contract())) continue;
			unused.add("`" + capability.path() + "` (\"" + String.join("\", \"", entry.getValue()) + "\")");
		}
		if (unused.isEmpty()) return null;
		return "Its name mentions what these optional contracts provide, and the source does not use them yet: "
				+ String.join(", ", unused) + ". Use them if they fit the concept; ignore this if they do not.";
	}

	/** Words that make a carried thing read as hot or alight (its name or description). */
	private static final Set<String> HOT_OR_LIT = Set.of("magma", "molten", "lava", "searing", "blazing", "ember",
			"embers", "glow", "glowing", "glows", "incandescent", "radiant", "luminous", "lantern", "torch", "lamp",
			"flaming", "burning", "lit", "smoldering", "smouldering", "sunlit", "shining");

	/**
	 * For `preview`: capabilities the built result's own shape suggests and its source leaves out, judged from the
	 * spec rather than from words. Each is a narrow case where the live world's inventions stopped short: a weapon,
	 * power, machine, or creature heard only through borrowed vanilla sounds; a hot or glowing carried thing that
	 * lights nothing. Null when none applies.
	 */
	static String contentHint(GeneratedContentSpec content, String resultText, String sources) {
		return contentHint(content, resultText, sources, contract -> true);
	}

	static String contentHint(GeneratedContentSpec content, String resultText, String sources,
			java.util.function.Predicate<String> offered) {
		if (content == null) return null;
		List<String> hints = new ArrayList<>();
		String action = signatureAction(content);
		if (action != null && offered.test("sounds.md") && (content.sounds() == null || content.sounds().isEmpty())
				&& !capability("sounds.md").used().matcher(sources).find()) {
			hints.add("Its signature action (" + action + ") is heard only through vanilla sounds. If none of them is truly "
					+ "its own sound, `reference/contracts/sounds.md` synthesizes one from a short JSON recipe (a charge "
					+ "whine and crack, a motor's hum, a zap); keep vanilla where it already fits.");
		}
		boolean carried = content.block() == null && content.entity() == null && content.fluid() == null;
		boolean lit = content.fx() != null && content.fx().light() != null;
		if (carried && !lit && offered.test("screen-fx.md") && !capability("screen-fx.md").used().matcher(sources).find()) {
			List<String> hot = new ArrayList<>();
			for (String word : words(resultText)) if (HOT_OR_LIT.contains(word)) hot.add(word);
			boolean glowing = content.renderFx() != null && !content.renderFx().glows().isEmpty();
			if (!hot.isEmpty() || glowing) {
				hints.add("It reads as " + (hot.isEmpty() ? "glowing (a glow layer)" : "hot or alight (\""
						+ String.join("\", \"", hot) + "\")") +" yet lights nothing around it; "
						+ "`reference/contracts/screen-fx.md` (`DynamicLightSpec`) lets it light the cave it is carried "
						+ "through, if that fits.");
			}
		}
		if (content.block() != null && content.block().plain() == null && offered.test("plain-blocks.md") && plainEligible(content, sources)) {
			hints.add("Nothing in it needs a block entity: `.withPlain(DynamicPlainBlock.single())` (or named states) on its "
					+ "DynamicBlockProperties places it as a plain block that fills worlds like a vanilla block "
					+ "(`reference/contracts/plain-blocks.md`); keep it ordinary only if it will gain per-block data.");
		}
		return hints.isEmpty() ? null : String.join(" ", hints);
	}

	/** Whether the result would pass as a plain block as it stands (preview's hint toward {@code withPlain}). */
	static boolean plainEligible(GeneratedContentSpec content, String sources) {
		var block = content.block();
		var plain = block.withPlain(com.yeyito.littlechemistry.content.DynamicPlainBlock.single());
		var outcome = com.yeyito.littlechemistry.content.ValidationProblems.collect(() -> {
			com.yeyito.littlechemistry.plain.PlainValidation.validateDefinition(
					com.yeyito.littlechemistry.content.DynamicContentType.BLOCK, plain, content.blockModel(),
					content.item(), content.workstation(), content.storage(), content.connections(), content.transport(),
					content.renderFx(), content.behaviorSource());
			return Boolean.TRUE;
		});
		return outcome.failure() == null && outcome.problems().isEmpty();
	}

	/** What a result does that players hear: null for things whose sound is just a material's. */
	private static String signatureAction(GeneratedContentSpec content) {
		if (content.abilities() != null && !content.abilities().abilities().isEmpty()) return "its abilities";
		if (content.item() != null && (content.item().heldType() == DynamicHeldType.BOW
				|| content.item().heldType() == DynamicHeldType.CROSSBOW)) return "firing it";
		if (content.transport() != null && content.transport().energy() != null) return "running on power";
		if (content.entity() != null) return "the creature or vehicle itself";
		return null;
	}

	private static Capability capability(String contract) {
		for (Capability capability : CAPABILITIES) if (capability.contract().equals(contract)) return capability;
		throw new IllegalArgumentException(contract);
	}

	/**
	 * The words a request is made of: the displayName plus its recipe's ingredient names. An invented ingredient's
	 * description and mechanics stay out: their prose ("cable", "rain", "power") pointed every craft made from it at
	 * unrelated contracts, and noisy pointers teach the model to skip them.
	 */
	static String requestText(GenerationRequest request, String chosenDisplayName) {
		StringBuilder text = new StringBuilder();
		if (request.fixedDisplayName() != null) text.append(request.fixedDisplayName()).append(' ');
		if (chosenDisplayName != null) text.append(chosenDisplayName).append(' ');
		if (request.recipeContext() != null) appendNames(request.recipeContext(), text);
		return text.toString();
	}

	/**
	 * The words of the result itself: its name and, when given, its description. `preview` hints from the name, so
	 * an axe crafted with a sapling is not told about worldgen; the result's own name says what it is.
	 */
	static String resultText(GenerationRequest request, String chosenDisplayName, String description) {
		StringBuilder text = new StringBuilder();
		if (request.fixedDisplayName() != null) text.append(request.fixedDisplayName()).append(' ');
		if (chosenDisplayName != null) text.append(chosenDisplayName).append(' ');
		if (description != null) text.append(description);
		return text.toString();
	}

	private static void appendNames(JsonElement element, StringBuilder text) {
		if (element == null || element.isJsonNull()) return;
		if (element.isJsonArray()) {
			for (JsonElement child : element.getAsJsonArray()) {
				if (child.isJsonPrimitive() && child.getAsJsonPrimitive().isString()) {
					text.append(child.getAsString()).append(' '); // a bare grid of item ids
				} else {
					appendNames(child, text);
				}
			}
		} else if (element instanceof JsonObject object) {
			for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
				JsonElement value = entry.getValue();
				if (entry.getKey().equals("displayName") && value.isJsonPrimitive()) {
					text.append(value.getAsString()).append(' ');
				} else if (value.isJsonArray() || value.isJsonObject()) {
					if (entry.getKey().equals("gameplayProperties") || entry.getKey().equals("behavior")) continue;
					appendNames(value, text);
				}
			}
		}
	}

	private static Set<String> words(String text) {
		Set<String> words = new LinkedHashSet<>();
		var matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
		while (matcher.find()) {
			String word = matcher.group();
			words.add(word);
			if (word.length() > 3 && word.endsWith("s") && !word.endsWith("ss")) words.add(word.substring(0, word.length() - 1));
		}
		return words;
	}
}
