package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.core.registries.Registries;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enforces {@link DynamicRealmRules}: in a realm, its spec's rules; in any other level, rules a host registered with
 * {@link Realms#setRules}. Everything is opt-in: a level without rules runs vanilla code paths only (one map lookup).
 */
public final class RealmRulesEngine {
	public static final Identifier FALL_MODIFIER = RealmFiles.id("realm_fall_damage");
	/** Rules hosts set for levels that are not realms (dimension id -> rules). */
	private static final Map<String, DynamicRealmRules> HOST = new ConcurrentHashMap<>();
	/** Per level: the game rules seen there (the server's with this level's overrides), rebuilt when either changes. */
	private static final Map<ResourceKey<Level>, Overlay> OVERLAYS = new ConcurrentHashMap<>();
	private static volatile long globalVersion;
	/** Game modes players had before a realm set theirs (uuid -> mode), kept in realm-gamemodes.json. */
	private static final Map<String, String> PREVIOUS_MODES = new HashMap<>();
	private static @Nullable Path modesFile;
	private static @Nullable Path hostFile;

	private record Overlay(DynamicRealmRules rules, long version, GameRules rules0) {
	}

	private RealmRulesEngine() {
	}

	static void register() {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> mayBreak(player, level, pos, state));
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
				mayBreak(player, level, pos, level.getBlockState(pos)) ? InteractionResult.PASS : InteractionResult.FAIL);
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> changedLevel(player, from, to));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			if (oldPlayer.level() != newPlayer.level()) changedLevel(newPlayer, oldPlayer.level(), newPlayer.level());
			else applyAttributes(newPlayer, newPlayer.level());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			loadModes(server);
			enter(handler.player, handler.player.level());
		});
	}

	// ---- lookup

	/** The rules in force in {@code level} (client or server), or null for vanilla. */
	public static @Nullable DynamicRealmRules rules(Level level) {
		DynamicContentDefinition realm = DynamicDimensions.realmOf(level);
		if (realm != null) {
			DynamicRealmRules rules = realm.dimension().rules();
			return rules.isVanilla() ? null : rules;
		}
		return HOST.isEmpty() ? null : HOST.get(level.dimension().identifier().toString());
	}

	static synchronized void setHostRules(String dimension, @Nullable DynamicRealmRules rules) {
		if (rules == null || rules.isVanilla()) HOST.remove(dimension);
		else HOST.put(dimension, rules);
		OVERLAYS.clear();
		saveHost();
	}

	/** Reads the host rules saved with this world (realm-rules.json). */
	static synchronized void loadHost(MinecraftServer server) {
		HOST.clear();
		OVERLAYS.clear();
		hostFile = RealmFiles.file(server, "realm-rules.json");
		if (!Files.isRegularFile(hostFile)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(hostFile, StandardCharsets.UTF_8)).getAsJsonObject();
			for (var entry : root.entrySet()) {
				try {
					HOST.put(entry.getKey(), RealmJson.decodeRules(entry.getValue().getAsJsonObject()));
				} catch (RuntimeException broken) {
					RealmFiles.LOGGER.error("Skipping rules for {} that do not load: {}", entry.getKey(), broken.getMessage());
				}
			}
		} catch (IOException | RuntimeException failure) {
			RealmFiles.LOGGER.error("Could not read realm rules from {}", hostFile, failure);
		}
	}

	private static void saveHost() {
		if (hostFile == null) return;
		JsonObject root = new JsonObject();
		HOST.forEach((dimension, rules) -> root.add(dimension, RealmJson.encodeRules(rules)));
		try {
			Files.createDirectories(hostFile.getParent());
			Path temporary = hostFile.resolveSibling(hostFile.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, hostFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			RealmFiles.LOGGER.warn("Could not save realm rules", failure);
		}
	}

	static Map<String, DynamicRealmRules> hostRules() {
		return Map.copyOf(HOST);
	}

	// ---- game rules

	/** Called when any server game rule changes. */
	public static void globalRulesChanged() {
		globalVersion++;
	}

	/**
	 * The game rules {@code level} sees: the server's, or a copy with the level's overrides. The copy is rebuilt only
	 * when the server's rules or the level's rules change.
	 */
	public static GameRules gameRules(ServerLevel level, GameRules global) {
		DynamicRealmRules rules = rules(level);
		if (rules == null || rules.gameRules().isEmpty()) return global;
		Overlay overlay = OVERLAYS.get(level.dimension());
		long version = globalVersion;
		if (overlay == null || overlay.version() != version || !overlay.rules().equals(rules)) {
			GameRules copy = global.copy(level.enabledFeatures());
			rules.gameRules().forEach((id, value) -> set(copy, id, value));
			overlay = new Overlay(rules, version, copy);
			OVERLAYS.put(level.dimension(), overlay);
		}
		return overlay.rules0();
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void set(GameRules rules, String id, String value) {
		Identifier key = Identifier.tryParse(id);
		GameRule rule = key == null ? null : BuiltInRegistries.GAME_RULE.getValue(key);
		if (rule == null) {
			RealmFiles.LOGGER.warn("Realm game rule {} does not exist", id);
			return;
		}
		var parsed = rule.deserialize(value);
		if (parsed.result().isEmpty()) {
			RealmFiles.LOGGER.warn("Realm game rule {} cannot be {}", id, value);
			return;
		}
		rules.set(rule, parsed.result().get(), null);
	}

	/** Checks game-rule overrides for verify: every id must be a game rule and every value valid for it. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static List<String> problems(DynamicRealmRules rules) {
		List<String> problems = new java.util.ArrayList<>();
		rules.gameRules().forEach((id, value) -> {
			Identifier key = Identifier.tryParse(id);
			GameRule rule = key == null ? null : BuiltInRegistries.GAME_RULE.getValue(key);
			if (rule == null) problems.add("Game rule " + id + " does not exist");
			else if (rule.deserialize(value).result().isEmpty()) problems.add("Game rule " + id + " cannot be " + value);
		});
		for (String block : rules.breakable()) problems.addAll(blockProblem(block));
		for (String block : rules.placeable()) problems.addAll(blockProblem(block));
		return problems;
	}

	private static List<String> blockProblem(String entry) {
		if (entry.equals("generated") || entry.startsWith("content:") || entry.startsWith("#")) return List.of();
		String id = entry.contains("[") ? entry.substring(0, entry.indexOf('[')) : entry;
		Identifier key = Identifier.tryParse(id);
		return key != null && BuiltInRegistries.BLOCK.containsKey(key) ? List.of() : List.of("Rule block " + entry + " is not a block");
	}

	// ---- building

	static boolean mayBreak(Player player, Level level, BlockPos pos, BlockState state) {
		DynamicRealmRules rules = rules(level);
		if (rules == null || bypasses(player)) return true;
		if (Boolean.FALSE.equals(rules.breakBlocks())) return false;
		return rules.breakable().isEmpty() || matches(rules.breakable(), level, pos, state);
	}

	/** Whether {@code player} may place {@code state} at {@code pos} (BlockItem placement, see RealmPlaceMixin). */
	public static boolean mayPlace(@Nullable Player player, Level level, BlockPos pos, BlockState state) {
		if (player == null) return true;
		DynamicRealmRules rules = rules(level);
		if (rules == null || bypasses(player)) return true;
		if (Boolean.FALSE.equals(rules.placeBlocks())) return false;
		return rules.placeable().isEmpty() || matches(rules.placeable(), level, pos, state);
	}

	/** Creative players (builders, operators) are not bound by build rules; set a game mode rule to bind everyone. */
	private static boolean bypasses(Player player) {
		return player.isCreative();
	}

	static boolean matches(List<String> entries, Level level, BlockPos pos, BlockState state) {
		Identifier blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		Identifier content = contentOf(level, pos, state);
		for (String entry : entries) {
			if (entry.equals("generated")) {
				if (content != null) return true;
			} else if (entry.startsWith("content:")) {
				if (content != null && content.getPath().equals(entry.substring("content:".length()))) return true;
			} else if (entry.startsWith("#")) {
				Identifier tag = Identifier.tryParse(entry.substring(1));
				if (tag != null && state.is(TagKey.create(Registries.BLOCK, tag))) return true;
			} else {
				String id = entry.contains("[") ? entry.substring(0, entry.indexOf('[')) : entry;
				if (blockId.toString().equals(id)) return true;
			}
		}
		return false;
	}

	/** The generated content a block is, or null for a plain block. */
	private static @Nullable Identifier contentOf(Level level, BlockPos pos, BlockState state) {
		Block block = state.getBlock();
		if (block instanceof com.yeyito.littlechemistry.worldgen.NaturalCubeBlock cube && cube.definition() != null) {
			return RealmFiles.id(cube.definition().name());
		}
		if (block instanceof com.yeyito.littlechemistry.worldgen.NaturalPlantBlock plant && plant.definition() != null) {
			return RealmFiles.id(plant.definition().name());
		}
		if (level.getBlockEntity(pos) instanceof com.yeyito.littlechemistry.content.DynamicBlockEntity entity) {
			return entity.contentId();
		}
		return null;
	}

	// ---- entering and leaving

	private static void changedLevel(ServerPlayer player, ServerLevel from, ServerLevel to) {
		DynamicRealmRules left = rules(from);
		DynamicRealmRules entered = rules(to);
		loadModes(player.level().getServer());
		if (left != null && left.gamemode() != null && left.restoreGamemode()
				&& (entered == null || entered.gamemode() == null)) {
			String previous;
			synchronized (PREVIOUS_MODES) {
				previous = PREVIOUS_MODES.remove(player.getStringUUID());
				saveModes();
			}
			if (previous != null) player.setGameMode(GameType.byName(previous));
		}
		enter(player, to);
	}

	private static void enter(ServerPlayer player, ServerLevel level) {
		applyAttributes(player, level);
		DynamicRealmRules rules = rules(level);
		if (rules == null || rules.gamemode() == null) return;
		GameType wanted = GameType.byName(rules.gamemode());
		if (player.gameMode() == wanted) return;
		if (rules.restoreGamemode()) {
			synchronized (PREVIOUS_MODES) {
				PREVIOUS_MODES.putIfAbsent(player.getStringUUID(), player.gameMode().getName());
				saveModes();
			}
		}
		player.setGameMode(wanted);
	}

	/** Fall damage multiplier of the level as a transient attribute modifier. */
	static void applyAttributes(LivingEntity entity, Level level) {
		AttributeInstance fall = entity.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER);
		if (fall == null) return;
		DynamicRealmRules rules = rules(level);
		Float factor = rules == null ? null : rules.fallDamage();
		if (factor == null || Math.abs(factor - 1F) < 1.0E-4F) {
			if (fall.getModifier(FALL_MODIFIER) != null) fall.removeModifier(FALL_MODIFIER);
			return;
		}
		fall.addOrUpdateTransientModifier(new AttributeModifier(FALL_MODIFIER, factor - 1F,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	/** Whether food drains for {@code player} where they are. */
	public static boolean hungerDrains(Player player) {
		DynamicRealmRules rules = rules(player.level());
		return rules == null || !Boolean.FALSE.equals(rules.hunger());
	}

	/** Fixed weather of {@code level}: 0 clear, 1 rain, 2 thunder, or -1 when it follows the overworld. */
	public static int fixedWeather(Level level) {
		DynamicRealmRules rules = rules(level);
		if (rules == null || rules.weather() == null) return -1;
		return switch (rules.weather()) {
			case "rain" -> 1;
			case "thunder" -> 2;
			default -> 0;
		};
	}

	/** Keeps the dying player's level's keep-inventory rule when they respawn elsewhere. */
	public static boolean keepInventory(ServerPlayer oldPlayer) {
		return oldPlayer.level().getGameRules().get(GameRules.KEEP_INVENTORY);
	}

	// ---- game mode memory

	private static void loadModes(MinecraftServer server) {
		Path wanted = RealmFiles.file(server, "realm-gamemodes.json");
		synchronized (PREVIOUS_MODES) {
			if (Objects.equals(modesFile, wanted)) return;
			modesFile = wanted;
			PREVIOUS_MODES.clear();
			if (!Files.isRegularFile(wanted)) return;
			try {
				JsonObject root = JsonParser.parseString(Files.readString(wanted, StandardCharsets.UTF_8)).getAsJsonObject();
				root.entrySet().forEach(entry -> PREVIOUS_MODES.put(entry.getKey(), entry.getValue().getAsString()));
			} catch (IOException | RuntimeException failure) {
				RealmFiles.LOGGER.warn("Could not read realm game modes", failure);
			}
		}
	}

	private static void saveModes() {
		if (modesFile == null) return;
		JsonObject root = new JsonObject();
		PREVIOUS_MODES.forEach(root::addProperty);
		try {
			Files.createDirectories(modesFile.getParent());
			Path temporary = modesFile.resolveSibling(modesFile.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, modesFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			RealmFiles.LOGGER.warn("Could not save realm game modes", failure);
		}
	}

	static void reset() {
		synchronized (RealmRulesEngine.class) {
			HOST.clear();
			hostFile = null;
		}
		OVERLAYS.clear();
		synchronized (PREVIOUS_MODES) {
			modesFile = null;
			PREVIOUS_MODES.clear();
		}
	}
}
