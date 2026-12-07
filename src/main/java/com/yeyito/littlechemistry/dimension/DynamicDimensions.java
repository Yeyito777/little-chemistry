package com.yeyito.littlechemistry.dimension;

import com.google.common.collect.ImmutableList;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.dimension.mixin.RealmServerAccessor;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI-invented dimensions (realms), live. A content with a {@link DynamicDimensionSpec} opens the level
 * {@code little_chemistry:<content id>}: when it is committed, the server binds a free realm carrier (a pre-registered
 * dimension type, its biomes and clock, swapped to the definition's values on the server and on every client from the
 * synced catalog), builds the chunk generator, and adds a {@link ServerLevel} to the running server between ticks. No
 * restart, data pack reload, or reconnect. The level is saved under {@code dimensions/little_chemistry/<id>/} like any
 * other and recreated from the catalog when the server starts. Deleting the content sends its players home, saves and
 * unloads the level, and archives its region files under {@code little-chemistry/archived-realms/}.
 *
 * <p>Behavior code travels with {@link #teleport}, {@link #returnHome}, and {@link #travel}.</p>
 */
public final class DynamicDimensions {
	public static final Identifier GRAVITY_MODIFIER = LittleChemistry.id("realm_gravity");
	private static final RealmCarriers SERVER = new RealmCarriers("server", false);
	private static final RealmCarriers CLIENT = new RealmCarriers("client", true);
	private static volatile List<DynamicContentDefinition> latest = List.of();
	/** The content catalog last handed to {@link #rebind} (realms of contents are picked from it). */
	private static volatile List<DynamicContentDefinition> lastCatalog = List.of();
	private static volatile @Nullable MinecraftServer server;
	private static volatile @Nullable ClientTarget client;
	private static volatile boolean stopping;
	private static volatile boolean syncRequested;
	private static boolean levelsTicking;
	/** Server thread: realm content name -> its loaded level. */
	private static final Map<String, ServerLevel> LOADED = new LinkedHashMap<>();
	/** Server thread: bench and stats. */
	static final RealmStats STATS = new RealmStats();

	private DynamicDimensions() {
	}

	/** Where the client side binds (set by the client entrypoint; absent on a dedicated server). */
	public interface ClientTarget {
		@Nullable RegistryAccess registryAccess();

		boolean isSameThread();

		void execute(Runnable task);

		/** Called on the client thread after carriers of {@code slots} changed value. */
		void rebound(List<Integer> slots);
	}

	public static void register() {
		Registry.register(BuiltInRegistries.BIOME_SOURCE, LittleChemistry.id("realm"), RealmBiomeSource.CODEC);
		RealmPortalBlock.register();
		RealmStore.register();
		ServerLifecycleEvents.SERVER_STARTING.register(started -> {
			server = started;
			stopping = false;
			LOADED.clear();
			SERVER.reset();
			RealmReturns.load(null);
			RealmClocks.load(started);
			RealmStore.load(started);
			RealmLinks.reset();
			RealmRulesEngine.reset();
			RealmRulesEngine.loadHost(started);
			computeLatest();
			syncRequested = true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(stoppingServer -> stopping = true);
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			if (server == stopped) server = null;
			LOADED.clear();
			SERVER.reset();
			stopping = false;
			RealmStore.load(null);
			RealmClocks.load(null);
			RealmLinks.reset();
			RealmRulesEngine.reset();
		});
		ServerTickEvents.END_SERVER_TICK.register(DynamicDimensions::endTick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> applyGravity(entity, level));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> applyGravity(player, to));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> applyGravity(newPlayer, newPlayer.level()));
		RealmPortals.register();
		RealmRulesEngine.register();
		RealmLinks.register();
		RealmCommands.register();
		RealmGraphCommands.register();
	}

	public static void setClientTarget(@Nullable ClientTarget target) {
		client = target;
		CLIENT.reset();
	}

	public static @Nullable ClientTarget clientTarget() {
		return client;
	}

	public static void clientDisconnected() {
		CLIENT.reset();
		RealmStore.clearClient();
		if (server == null) {
			latest = List.of();
		}
	}

	/** Set by the server tick mixin around the level loop. */
	public static void levelsTicking(boolean value) {
		levelsTicking = value;
	}

	// ---- catalog binding

	/** Called whenever this process's visible catalog changes (server and client). */
	public static void rebind(List<DynamicContentDefinition> definitions) {
		lastCatalog = List.copyOf(definitions);
		recompute();
	}

	/** This process's realms: catalog realms plus standalone ones. */
	private static void computeLatest() {
		List<DynamicContentDefinition> realms = new ArrayList<>();
		Set<String> names = new java.util.HashSet<>();
		for (DynamicContentDefinition definition : lastCatalog) {
			if (definition.dimension() != null && definition.dimension().slot() >= 0) {
				realms.add(definition);
				names.add(definition.name());
			}
		}
		for (DynamicContentDefinition standalone : RealmStore.definitions(server == null)) {
			if (names.add(standalone.name())) realms.add(standalone);
		}
		latest = List.copyOf(realms);
		RealmLinks.invalidate();
	}

	/** Recomputes this process's realms (catalog realms plus standalone ones) and binds them. */
	static void recompute() {
		computeLatest();
		MinecraftServer current = server;
		if (current != null && !stopping) {
			syncRequested = true;
			if (current.isSameThread() && !levelsTicking) syncServer(current);
			else if (!current.isSameThread()) current.execute(() -> {
				if (!levelsTicking) syncServer(current);
			});
		}
		ClientTarget target = client;
		if (target != null) {
			if (target.isSameThread()) applyClient(target);
			else target.execute(() -> applyClient(target));
		}
	}

	/** Binds a client connection's registries to the current catalog (also after it reconnects). */
	public static void applyClient(@Nullable ClientTarget target) {
		if (target == null) return;
		RegistryAccess access = target.registryAccess();
		if (access == null) return;
		MinecraftServer current = server;
		// An integrated server shares nothing with its client's synced registries, but guard anyway.
		if (current != null && access.lookupOrThrow(Registries.BIOME) == current.registryAccess().lookupOrThrow(Registries.BIOME)) {
			return;
		}
		List<Integer> changed = CLIENT.apply(access, latest, List.of(), null);
		if (!changed.isEmpty()) target.rebound(changed);
	}

	private static void endTick(MinecraftServer running) {
		if (syncRequested && running == server && !stopping) syncServer(running);
		RealmPortals.tick(running);
	}

	/**
	 * Brings the server's loaded realms in line with the catalog: unloads realms that were deleted (sending their
	 * players home), binds carriers, sets clocks, and creates levels for new realms. Server thread, outside the level
	 * loop.
	 */
	static synchronized void syncServer(MinecraftServer running) {
		if (running != server || stopping || !running.isSameThread() || levelsTicking) return;
		syncRequested = false;
		Set<String> contents = new java.util.HashSet<>();
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) contents.add(definition.name());
		boolean orphaned = false;
		for (String orphan : RealmStore.orphans(contents)) {
			RealmFiles.LOGGER.info("Realm {} goes with its deleted owner content", orphan);
			orphaned |= RealmStore.remove(running, orphan);
		}
		if (orphaned) computeLatest();
		Map<String, DynamicContentDefinition> wanted = new HashMap<>();
		for (DynamicContentDefinition definition : latest) wanted.put(definition.name(), definition);
		for (String name : List.copyOf(LOADED.keySet())) {
			DynamicContentDefinition definition = wanted.get(name);
			ServerLevel level = LOADED.get(name);
			if (definition == null || !SERVER.isBound(slotOf(level), definition)) unload(running, name, definition == null);
		}
		List<Integer> locked = new ArrayList<>();
		for (ServerLevel level : LOADED.values()) locked.add(slotOf(level));
		SERVER.apply(running.registryAccess(), latest, locked, running);
		for (DynamicContentDefinition definition : latest) {
			int slot = definition.dimension().slot();
			if (SERVER.isBroken(slot) || !SERVER.isBound(slot, definition)) continue;
			configureClock(running, definition);
			if (!LOADED.containsKey(definition.name())) {
				try {
					boolean fresh = !Files.isDirectory(((RealmServerAccessor) running).littlechemistry$storageSource()
							.getDimensionPath(RealmDefinitions.levelKey(definition.name())));
					if (fresh) startMorning(running, definition);
					create(running, definition);
				} catch (RuntimeException failure) {
					LittleChemistry.LOGGER.error("Could not create realm {}", definition.name(), failure);
				}
			}
		}
		RealmPortals.catalogChanged(running, wanted.keySet());
	}

	private static int slotOf(ServerLevel level) {
		Holder<DimensionType> type = level.dimensionTypeRegistration();
		String path = type.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		return path.startsWith("realm_") ? Integer.parseInt(path.substring("realm_".length())) : -1;
	}

	private static void configureClock(MinecraftServer running, DynamicContentDefinition definition) {
		DynamicRealmSky sky = definition.dimension().sky();
		var clock = running.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK)
				.get(RealmBuilder.clockKey(definition.dimension().slot())).orElse(null);
		if (clock == null) return;
		var clocks = running.clockManager();
		if (sky.fixedTime() >= 0) {
			clocks.setTotalTicks(clock, sky.fixedTime());
			clocks.setPaused(clock, true);
		} else {
			clocks.setPaused(clock, false);
			clocks.setRate(clock, 20F / sky.dayMinutes());
		}
	}

	/** A newly invented realm with a day cycle starts in the morning (its carrier's clock may be anywhere). */
	private static void startMorning(MinecraftServer running, DynamicContentDefinition definition) {
		if (definition.dimension().sky().fixedTime() >= 0) return;
		running.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).get(RealmBuilder.clockKey(definition.dimension().slot()))
				.ifPresent(clock -> running.clockManager().setTotalTicks(clock, 1000));
	}

	/** Seed of a realm: the world's seed mixed with its id, so the same realm regenerates identically. */
	static long seed(MinecraftServer running, String name) {
		long seed = running.getWorldGenSettings().options().seed();
		for (char character : name.toCharArray()) seed = seed * 31 + character;
		return seed ^ 0x5DEECE66DL;
	}

	private static void create(MinecraftServer running, DynamicContentDefinition definition) {
		long started = System.nanoTime();
		DynamicDimensionSpec spec = definition.dimension();
		RealmServerAccessor accessor = (RealmServerAccessor) running;
		ResourceKey<Level> key = RealmDefinitions.levelKey(definition.name());
		if (accessor.littlechemistry$levels().containsKey(key)) {
			LOADED.put(definition.name(), accessor.littlechemistry$levels().get(key));
			return;
		}
		long seed = seed(running, definition.name());
		ChunkGenerator generator = RealmBuilder.generator(running.registryAccess(), spec, spec.slot(), seed, definition,
				catalogByName());
		Holder<DimensionType> type = running.registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE)
				.getOrThrow(RealmBuilder.dimensionTypeKey(spec.slot()));
		LevelStem stem = new LevelStem(type, generator);
		DerivedLevelData data = new DerivedLevelData(running.getWorldData(), running.getWorldData().overworldData());
		ServerLevel level = new ServerLevel(running, accessor.littlechemistry$executor(), accessor.littlechemistry$storageSource(),
				data, key, stem, false, BiomeManager.obfuscateSeed(seed), ImmutableList.of(), false);
		level.getWorldBorder().setAbsoluteMaxSize(running.getAbsoluteMaxWorldSize());
		running.getPlayerList().addWorldborderListener(level);
		accessor.littlechemistry$levels().put(key, level);
		LOADED.put(definition.name(), level);
		ServerLevelEvents.LOAD.invoker().onLevelLoad(running, level);
		LittleChemistry.LOGGER.info("Realm {} is live ({} terrain, carrier {}) in {} ms", definition.name(),
				spec.terrain().style(), spec.slot(), (System.nanoTime() - started) / 1_000_000);
	}

	/** Sends a realm's players home, saves it, removes it from the server, and archives its files if it was deleted. */
	private static void unload(MinecraftServer running, String name, boolean deleted) {
		ServerLevel level = LOADED.remove(name);
		if (level == null) return;
		RealmServerAccessor accessor = (RealmServerAccessor) running;
		for (ServerPlayer player : List.copyOf(level.players())) {
			try {
				player.teleport(RealmReturns.homeTransition(player, level));
			} catch (RuntimeException failure) {
				LittleChemistry.LOGGER.warn("Could not send {} home from realm {}", player.getScoreboardName(), name, failure);
			}
			if (player.level() == level) {
				player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
			}
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
					"The realm " + name + " is gone; you were brought home."));
		}
		try {
			level.save(null, true, false);
		} catch (RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not save realm {} before unloading", name, failure);
		}
		accessor.littlechemistry$levels().remove(level.dimension());
		ServerLevelEvents.UNLOAD.invoker().onLevelUnload(running, level);
		try {
			level.close();
		} catch (IOException | RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not close realm {}", name, failure);
		}
		LittleChemistry.LOGGER.info("Realm {} unloaded{}", name, deleted ? " (deleted)" : "");
		if (deleted) archive(running, level.dimension());
	}

	private static void archive(MinecraftServer running, ResourceKey<Level> key) {
		RealmServerAccessor accessor = (RealmServerAccessor) running;
		Path folder = accessor.littlechemistry$storageSource().getDimensionPath(key);
		if (!Files.isDirectory(folder)) return;
		Path target = running.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
				.resolve("little-chemistry").resolve("archived-realms")
				.resolve(key.identifier().getPath() + "-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
		try {
			Files.createDirectories(target.getParent());
			Files.move(folder, target);
			LittleChemistry.LOGGER.info("Archived the region files of realm {} to {}", key.identifier(), target);
		} catch (IOException failure) {
			LittleChemistry.LOGGER.warn("Could not archive realm {} (its files stay in {})", key.identifier(), folder, failure);
		}
	}

	// ---- lookups

	/** The running server of this process, or null (client-only, tests). */
	public static @Nullable MinecraftServer server() {
		return server;
	}

	static Map<String, DynamicContentDefinition> catalogByName() {
		Map<String, DynamicContentDefinition> result = new HashMap<>();
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) result.put(definition.name(), definition);
		return result;
	}

	static List<DynamicContentDefinition> realms() {
		return latest;
	}

	static Map<String, ServerLevel> loaded() {
		return LOADED;
	}

	/** The realm definition bound to a carrier slot in this process, or null. */
	public static @Nullable DynamicContentDefinition bySlot(int slot) {
		for (DynamicContentDefinition definition : latest) if (definition.dimension().slot() == slot) return definition;
		return null;
	}

	/** The realm definition of a level, or null for any other level. */
	public static @Nullable DynamicContentDefinition realmOf(Level level) {
		String name = RealmDefinitions.contentName(level.dimension());
		if (name == null) return null;
		for (DynamicContentDefinition definition : latest) if (definition.name().equals(name)) return definition;
		return null;
	}

	public static boolean isRealm(Level level) {
		return realmOf(level) != null;
	}

	/** The live level of a realm by content id ({@code crystal_cavern_portal_frame}), or null. */
	public static @Nullable ServerLevel level(MinecraftServer running, String contentName) {
		return running.getLevel(RealmDefinitions.levelKey(strip(contentName)));
	}

	private static String strip(String name) {
		return name.startsWith("content:") ? name.substring("content:".length())
				: name.startsWith(LittleChemistry.MOD_ID + ":") ? name.substring(LittleChemistry.MOD_ID.length() + 1) : name;
	}

	// ---- travel API

	/**
	 * Sends an entity to a realm (by its content id), arriving on safe ground near x/z 0 (or the realm's last arrival
	 * of this entity), remembering where it came from for {@link #returnHome}. Returns false if the realm does not exist.
	 */
	public static boolean teleport(Entity entity, String realmContentName) {
		return teleport(entity, realmContentName, null);
	}

	/** Like {@link #teleport(Entity, String)}, arriving near {@code near} (x/z; y is searched). */
	public static boolean teleport(Entity entity, String realmContentName, @Nullable BlockPos near) {
		if (!(entity.level() instanceof ServerLevel from)) return false;
		String name = strip(realmContentName);
		ServerLevel target = level(from.getServer(), name);
		DynamicContentDefinition definition = target == null ? null : realmOf(target);
		if (target == null || definition == null) return false;
		if (from != target) RealmReturns.remember(entity, from, name);
		BlockPos column = near != null ? near : new BlockPos(0, 0, 0);
		Vec3 arrival = RealmArrival.find(target, definition, column);
		DynamicRealmPortal portal = definition.dimension().portal();
		Entity moved = entity.teleport(new TeleportTransition(target, arrival, Vec3.ZERO, entity.getYRot(), entity.getXRot(),
				Set.of(), RealmPortals.arrivalSound(portal)));
		return moved != null;
	}

	/**
	 * Brings an entity back from a realm to where it entered from (or its respawn point / the world spawn). Returns
	 * false when it is not in a realm.
	 */
	public static boolean returnHome(Entity entity) {
		if (!(entity.level() instanceof ServerLevel from) || !isRealm(from)) return false;
		TeleportTransition home = RealmReturns.homeTransition(entity, from);
		return entity.teleport(home) != null;
	}

	/** In the owner's realm: go home; anywhere else: go to the owner's realm. For travel items and charms. */
	public static boolean travel(Entity entity, DynamicContentDefinition owner) {
		if (owner == null || owner.dimension() == null) return false;
		ServerLevel current = entity.level() instanceof ServerLevel level ? level : null;
		if (current != null && owner.name().equals(RealmDefinitions.contentName(current.dimension()))) return returnHome(entity);
		return teleport(entity, owner.name());
	}

	// ---- gravity

	static void applyGravity(Entity entity, Level level) {
		if (!(entity instanceof LivingEntity living)) return;
		AttributeInstance gravity = living.getAttribute(Attributes.GRAVITY);
		if (gravity == null) return;
		DynamicContentDefinition realm = realmOf(level);
		float factor = realm == null ? 1F : realm.dimension().gravity();
		if (Math.abs(factor - 1F) < 1.0E-4F) {
			if (gravity.getModifier(GRAVITY_MODIFIER) != null) gravity.removeModifier(GRAVITY_MODIFIER);
			return;
		}
		gravity.addOrUpdateTransientModifier(new AttributeModifier(GRAVITY_MODIFIER, factor - 1F,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}
}
