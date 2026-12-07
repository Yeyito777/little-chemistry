package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Rules that apply inside one level (a realm, or any dimension a host registers rules for). Every field is optional:
 * null / empty means vanilla, so {@link #VANILLA} changes nothing.
 *
 * @param breakBlocks     false: players cannot break blocks here (true/null: they can)
 * @param breakable       when non-empty, only these blocks may be broken (ids, {@code #tags}, {@code content:<name>},
 *                        {@code generated} = any generated block)
 * @param placeBlocks     false: players cannot place blocks here
 * @param placeable       when non-empty, only these blocks may be placed (same forms)
 * @param gamemode        survival/creative/adventure/spectator set on entry, or null to keep the player's
 * @param restoreGamemode give back the player's previous game mode when they leave (with {@code gamemode})
 * @param respawn         where players who die here respawn: null/{@code vanilla} (bed or world spawn),
 *                        {@code here} (this level, at {@code respawnAt}), {@code world_spawn}, or {@code point}
 *                        ({@code respawnDimension} at {@code respawnAt})
 * @param respawnDimension level id for {@code respawn = point}
 * @param respawnAt       arrival used for {@code here}/{@code point} (null = the level's own arrival rule)
 * @param weather         fixed weather here: clear, rain, thunder (null: follows the overworld's)
 * @param setSpawn        beds and respawn anchors set the spawn point and allow sleeping here
 * @param fallDamage      fall damage multiplier for players here (0 none, 1 vanilla, up to 10)
 * @param hunger          false: food does not drain here
 * @param gameRules       any vanilla game rule overridden only in this level ({@code keep_inventory},
 *                        {@code mob_griefing}, {@code pvp}, {@code natural_health_regeneration}, {@code fall_damage},
 *                        {@code spawn_mobs}, {@code random_tick_speed} ...), by id to value
 */
public record DynamicRealmRules(@Nullable Boolean breakBlocks, List<String> breakable, @Nullable Boolean placeBlocks,
		List<String> placeable, @Nullable String gamemode, boolean restoreGamemode, @Nullable String respawn,
		@Nullable String respawnDimension, @Nullable DynamicRealmArrival respawnAt, @Nullable String weather,
		@Nullable Boolean setSpawn, @Nullable Float fallDamage, @Nullable Boolean hunger, Map<String, String> gameRules) {
	public static final DynamicRealmRules VANILLA = new DynamicRealmRules(null, List.of(), null, List.of(), null, false,
			null, null, null, null, null, null, null, Map.of());
	public static final List<String> GAMEMODES = List.of("survival", "creative", "adventure", "spectator");
	public static final List<String> RESPAWNS = List.of("vanilla", "here", "world_spawn", "point");
	public static final List<String> WEATHERS = List.of("clear", "rain", "thunder");

	public DynamicRealmRules {
		breakable = normalizeBlocks(breakable, "breakable");
		placeable = normalizeBlocks(placeable, "placeable");
		gamemode = choice(gamemode, GAMEMODES, "gamemode");
		respawn = choice(respawn, RESPAWNS, "respawn");
		if ("vanilla".equals(respawn)) respawn = null;
		weather = choice(weather, WEATHERS, "weather");
		if (respawnDimension != null && respawnDimension.isBlank()) respawnDimension = null;
		if (respawnDimension != null) respawnDimension = RealmText.id(respawnDimension, "respawn dimension", false);
		if ("point".equals(respawn) && respawnDimension == null) {
			ValidationProblems.report("respawn point needs a dimension (respawnAt(dimension, arrival))");
		}
		if (fallDamage != null && !(fallDamage >= 0 && fallDamage <= 10)) ValidationProblems.report("fallDamage must be 0-10");
		Map<String, String> rules = new LinkedHashMap<>();
		if (gameRules != null) {
			gameRules.forEach((key, value) -> {
				if (key == null || value == null || key.isBlank() || value.isBlank()) {
					ValidationProblems.report("Game rule overrides need a rule id and a value");
					return;
				}
				String id = key.strip().toLowerCase(Locale.ROOT);
				if (!id.contains(":")) id = "minecraft:" + id;
				rules.put(id, value.strip().toLowerCase(Locale.ROOT));
			});
		}
		gameRules = Map.copyOf(rules);
	}

	private static List<String> normalizeBlocks(@Nullable List<String> raw, String what) {
		List<String> result = new ArrayList<>();
		if (raw == null) return List.of();
		for (String value : raw) {
			if (value == null || value.isBlank()) continue;
			String entry = value.strip();
			if (entry.equals("generated") || entry.startsWith("content:")) {
				result.add(entry);
			} else if (entry.startsWith("#")) {
				String tag = entry.substring(1).toLowerCase(Locale.ROOT);
				if (!tag.contains(":")) tag = "minecraft:" + tag;
				result.add("#" + tag);
			} else {
				result.add(RealmText.block(entry, what + " block"));
			}
		}
		return List.copyOf(result);
	}

	private static @Nullable String choice(@Nullable String value, List<String> allowed, String what) {
		if (value == null || value.isBlank()) return null;
		String normalized = value.strip().toLowerCase(Locale.ROOT);
		if (!allowed.contains(normalized)) {
			ValidationProblems.report(what + " must be one of " + String.join(", ", allowed));
			return null;
		}
		return normalized;
	}

	public boolean isVanilla() {
		return equals(VANILLA);
	}

	public static DynamicRealmRules vanilla() {
		return VANILLA;
	}

	/** Players cannot break or place any block here. */
	public DynamicRealmRules noBuilding() {
		return new DynamicRealmRules(false, List.of(), false, List.of(), gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** Only these blocks may be broken (block ids, #tags, content:<name>, generated). */
	public DynamicRealmRules onlyBreak(String... blocks) {
		return new DynamicRealmRules(true, List.of(blocks), placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** Only these blocks may be placed. */
	public DynamicRealmRules onlyPlace(String... blocks) {
		return new DynamicRealmRules(breakBlocks, breakable, true, List.of(blocks), gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	public DynamicRealmRules withBreaking(boolean allowed) {
		return new DynamicRealmRules(allowed, breakable, placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	public DynamicRealmRules withPlacing(boolean allowed) {
		return new DynamicRealmRules(breakBlocks, breakable, allowed, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** Game mode set on entry; {@code restore} gives the previous one back on leaving. */
	public DynamicRealmRules withGamemode(String mode, boolean restore) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, mode, restore, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** Players who die here respawn here, at {@code at} (null: the level's arrival rule). */
	public DynamicRealmRules respawnHere(@Nullable DynamicRealmArrival at) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, "here",
				null, at, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** Players who die here respawn at the world spawn (ignoring beds). */
	public DynamicRealmRules respawnAtWorldSpawn() {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode,
				"world_spawn", null, null, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** Players who die here respawn in {@code dimension} (any level id) at {@code at}. */
	public DynamicRealmRules respawnAt(String dimension, DynamicRealmArrival at) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, "point",
				dimension, at, weather, setSpawn, fallDamage, hunger, gameRules);
	}

	/** clear, rain or thunder forever here. */
	public DynamicRealmRules withWeather(String value) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, value, setSpawn, fallDamage, hunger, gameRules);
	}

	public DynamicRealmRules withSetSpawn(boolean allowed) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, allowed, fallDamage, hunger, gameRules);
	}

	public DynamicRealmRules withFallDamage(float multiplier) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, multiplier, hunger, gameRules);
	}

	public DynamicRealmRules withHunger(boolean drains) {
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, drains, gameRules);
	}

	/** Overrides a vanilla game rule only here (e.g. {@code withGameRule("keep_inventory", "true")}). */
	public DynamicRealmRules withGameRule(String rule, String value) {
		Map<String, String> next = new LinkedHashMap<>(gameRules);
		next.put(rule, value);
		return new DynamicRealmRules(breakBlocks, breakable, placeBlocks, placeable, gamemode, restoreGamemode, respawn,
				respawnDimension, respawnAt, weather, setSpawn, fallDamage, hunger, next);
	}

	public DynamicRealmRules keepInventory(boolean value) {
		return withGameRule("keep_inventory", Boolean.toString(value));
	}

	public DynamicRealmRules mobGriefing(boolean value) {
		return withGameRule("mob_griefing", Boolean.toString(value));
	}

	public DynamicRealmRules pvp(boolean value) {
		return withGameRule("pvp", Boolean.toString(value));
	}

	public DynamicRealmRules naturalRegen(boolean value) {
		return withGameRule("natural_health_regeneration", Boolean.toString(value));
	}
}
