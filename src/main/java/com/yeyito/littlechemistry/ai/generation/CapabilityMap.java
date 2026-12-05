package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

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
			of("abilities.md", "an active power on a key (cast, shoot, dash, thrust, breathe fire), cooldowns, a mana/heat meter, HUD", "staff wand spell cast caster fireball firebolt mana magic magical "
					+ "sorcerer wizard dash blink jetpack thruster ability power superpower cooldown breathing",
					"DynamicAbilitySpec|\\.abilities\\(", "armor"),
			of("sounds.md", "its own sounds: music, instruments, radios, engines, machine hums, alarms, creature calls",
					"music musical song radio jukebox instrument kazoo flute guitar drum horn bell whistle trumpet violin "
							+ "harp piano ocarina melody speaker siren alarm engine chime roar sing singing boombox",
					"DynamicSound\\.fromJson|\\.sounds\\(", "entity"),
			of("effects.md", "a status effect or potion vanilla lacks (food, drink, gas, poison, curse)",
					"potion elixir tonic brew poison venom curse cursed sickness plague toxin frostbite infection gas",
					"DynamicEffectSpec|DynamicPotionSpec", ""),
			of("players.md", "changes its user's body: pose, wings, tail, transformation, size, flight, gliding",
					"wing winged tail halo transform transformation morph shapeshift disguise shrink shrinking glider "
							+ "gliding jetpack flight flying werewolf costume",
					"DynamicPlayerForms?\\b|\\.playerForm\\(", ""),
			of("screens.md", "a GUI (control panel, terminal, computer), text or pictures in the world, a readable book",
					"panel terminal computer console monitor screen display hologram keypad interface book journal diary "
							+ "lore manual guide notebook ledger letter newspaper scroll sign billboard",
					"DynamicScreenSpec|DynamicBook\\b|DynamicDisplay\\b|\\.screens\\(", ""),
			of("screen-fx.md", "light cast while carried; camera shake, flash, zoom, tint, visor overlay, blur, fog",
					"lantern torch flashlight lamp flashbang stun grenade goggles visor binoculars spyglass telescope "
							+ "scope zoom vision blind blinding dizzy earthquake",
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
			of("worldgen.md", "found in nature: ores, growing plants, mushrooms, crystals, ruins, shrines, wild spawns",
					"ore mineral vein deposit geode crystal mushroom fungus flower herb plant sapling berry bush grow "
							+ "grows growing wild ruin shrine temple nest fossil meteorite",
					"DynamicWorldgenSpec", ""),
			of("dimension.md", "a way into another world: portal, gate, key, rift, pocket realm",
					"portal realm dimension gate gateway rift otherworld",
					"DynamicDimensionSpec", ""),
			of("weather.md", "weather or the sky: rain, storms, snow, meteors, aurora, moons, eclipses",
					"weather rain storm snow blizzard thunder cloud meteor comet aurora moon eclipse sky tornado hail "
							+ "sandstorm",
					"DynamicWeatherSpec", ""),
			of("progression.md", "trade goods, coins, treasure/loot (chests, fishing, mobs), villager jobs, advancements, "
					+ "quests", "coin doubloon currency treasure loot trade trader merchant shop villager "
							+ "quest bounty trophy medal relic fishing lucky",
					"DynamicProgressionSpec|\\.progression\\(", ""),
			of("traits.md", "properties other inventions react to (magnetic, hot, fuel, toxic); wireless "
					+ "redstone, sensors", "magnet magnetic wireless remote sensor detector radioactive uranium toxic "
							+ "conductive heater",
					"DynamicTraits\\b", ""),
			of("transport.md", "energy, fluids, or items moving between blocks: cables, pipes, pumps, generators, batteries",
					"pipe pump cable conveyor generator battery dynamo solar duct tube turbine reactor",
					"DynamicTransportSpec|\\.transport\\(", ""),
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
			of("particles.md", "particle artwork of its own", "sparkle sparkling confetti ember", "\\.particles\\(", ""),
			of("live.md", "changes the game beyond its own callbacks: hook any Minecraft method",
					"gravity", "LiveFeature\\b", ""));

	private static final Pattern WORD = Pattern.compile("[a-z]+");

	private CapabilityMap() {
	}

	private static Capability of(String contract, String when, String triggers, String used, String kinds) {
		return new Capability(contract, when, Set.of(triggers.split(" ")), Pattern.compile(used),
				kinds.isEmpty() ? Set.of() : Set.of(kinds.split(" ")));
	}

	static List<Capability> capabilities() {
		return CAPABILITIES;
	}

	/** The API index lines: one per optional contract, saying when it applies. */
	static String indexLines() {
		StringBuilder lines = new StringBuilder();
		for (Capability capability : CAPABILITIES) {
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
		Map<Capability, List<String>> matched = matches(requestText);
		List<String> parts = new ArrayList<>();
		for (Map.Entry<Capability, List<String>> entry : matched.entrySet()) {
			if (parts.size() == 5) break;
			parts.add("`" + entry.getKey().path() + "` (" + String.join(", ", entry.getValue()) + ": "
					+ entry.getKey().when() + ")");
		}
		List<String> byKind = new ArrayList<>();
		for (Capability capability : CAPABILITIES) {
			if (capability.kinds().contains(kind) && !matched.containsKey(capability)) {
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
	 * For `preview`: capabilities the request's words point to that the result's source never uses. Null when none.
	 * Only words that name the capability outright count, so a hint stays rare and specific.
	 */
	static String unusedHint(String requestText, String sources) {
		List<String> unused = new ArrayList<>();
		for (Map.Entry<Capability, List<String>> entry : matches(requestText).entrySet()) {
			Capability capability = entry.getKey();
			if (capability.contract().equals("live.md") || capability.used().matcher(sources).find()) continue;
			unused.add("`" + capability.path() + "` (\"" + String.join("\", \"", entry.getValue()) + "\")");
		}
		if (unused.isEmpty()) return null;
		return "The request mentions what these optional contracts provide, and the result does not use them yet: "
				+ String.join(", ", unused) + ". Use them if they fit the concept; ignore this if they do not.";
	}

	/** The words a request is made of: the displayed name plus every string value of its recipe (ingredient names). */
	static String requestText(GenerationRequest request, String chosenDisplayName) {
		StringBuilder text = new StringBuilder();
		if (request.fixedDisplayName() != null) text.append(request.fixedDisplayName()).append(' ');
		if (chosenDisplayName != null) text.append(chosenDisplayName).append(' ');
		if (request.recipeContext() != null) appendValues(request.recipeContext(), text);
		return text.toString();
	}

	private static void appendValues(JsonElement element, StringBuilder text) {
		if (element == null || element.isJsonNull()) return;
		if (element.isJsonPrimitive()) {
			if (element.getAsJsonPrimitive().isString()) text.append(element.getAsString()).append(' ');
		} else if (element.isJsonArray()) {
			for (JsonElement child : element.getAsJsonArray()) appendValues(child, text);
		} else if (element instanceof JsonObject object) {
			for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
				// Engine identity and policy text, not the player's ingredients.
				if (entry.getKey().equals("cacheDiscriminator") || entry.getKey().equals("visualReferenceDigest")) continue;
				appendValues(entry.getValue(), text);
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
