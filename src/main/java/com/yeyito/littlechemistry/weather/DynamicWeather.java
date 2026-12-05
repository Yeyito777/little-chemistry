package com.yeyito.littlechemistry.weather;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicWeatherContext;
import com.yeyito.littlechemistry.behavior.WeatherExposureBehavior;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Invented weather on the server: starts events (naturally, by command, or from behavior code), runs their callbacks,
 * ends them, keeps them across restarts ({@code little-chemistry/weather.json}), and tells every client what is running.
 * Server thread only. Deleting or replacing content drops its events that no longer exist on the next tick.
 *
 * <p>Behavior code: {@code DynamicWeather.start(level, context.definition().name(), "acid_rain", 0)} (0 = the event's
 * own random duration, -1 = until stopped), {@code startAt(level, name, event, pos, radius, seconds)} for a local zone,
 * {@code startAround(entity, ...)} for a zone that follows an entity, and {@code stop(level, name, event)}.</p>
 */
public final class DynamicWeather {
	public static final int MAX_ACTIVE = 64;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final double EXPOSURE_RANGE = 64;
	private static final Map<DynamicWeatherEvent, WorldgenRefs.BiomeMatcher> MATCHERS =
			java.util.Collections.synchronizedMap(new IdentityHashMap<>());

	private static final List<ActiveWeather> ACTIVE = new ArrayList<>();
	private static @Nullable MinecraftServer server;
	private static @Nullable Path file;
	private static long nextUid = 1;
	private static boolean dirty;
	private static boolean changed;
	private static List<DynamicContentDefinition> catalog = List.of();
	private static List<Natural> naturals = List.of();
	/** Nanoseconds spent in {@link #tick} since start; for {@code /littlechemistry weather stats}. */
	static long tickNanos;
	static long ticks;

	private record Natural(DynamicContentDefinition definition, DynamicWeatherEvent event) {
	}

	private DynamicWeather() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(WeatherStatePayload.TYPE, WeatherStatePayload.CODEC, 256 * 1024);
		ServerLifecycleEvents.SERVER_STARTED.register(DynamicWeather::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> {
			save();
			synchronized (ACTIVE) {
				ACTIVE.clear();
			}
			server = null;
			file = null;
			catalog = List.of();
			naturals = List.of();
		});
		ServerTickEvents.END_SERVER_TICK.register(DynamicWeather::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> send(handler.getPlayer()));
		WeatherCommands.register();
	}

	// ---- Public API -------------------------------------------------------------------------------------------------

	/**
	 * Starts an event of a content everywhere in this level's dimension (where its biome filter allows). {@code seconds}
	 * 0 picks the event's own duration range, -1 runs until stopped. Starting one that already covers the dimension
	 * extends it instead. Returns its id, or -1 when the content, event, or dimension does not fit.
	 */
	public static long start(ServerLevel level, String content, String event, int seconds) {
		return begin(level, content, event, seconds, null, false);
	}

	/** Starts a local zone of {@code radius} blocks (4-256) around a position. */
	public static long startAt(ServerLevel level, String content, String event, BlockPos center, float radius,
			int seconds) {
		return begin(level, content, event, seconds, new ActiveWeather.Zone(center.getX() + 0.5, center.getY(),
				center.getZ() + 0.5, radius, null, -1), false);
	}

	/** Starts a local zone of {@code radius} blocks that follows an entity (a storm cloud mob, a cursed player). */
	public static long startAround(Entity entity, String content, String event, float radius, int seconds) {
		if (!(entity.level() instanceof ServerLevel level)) return -1;
		return begin(level, content, event, seconds, new ActiveWeather.Zone(entity.getX(), entity.getY(),
				entity.getZ(), radius, entity.getUUID(), entity.getId()), false);
	}

	/** Stops (fading out) every running copy of a content's event in this level; {@code event} null stops all of them. */
	public static int stop(ServerLevel level, String content, @Nullable String event) {
		String dimension = level.dimension().identifier().toString();
		int stopped = 0;
		synchronized (ACTIVE) {
			for (int i = 0; i < ACTIVE.size(); i++) {
				ActiveWeather weather = ACTIVE.get(i);
				if (!weather.dimension().equals(dimension) || !weather.content().equals(content)) continue;
				if (event != null && !weather.event().equals(event)) continue;
				if (fadeOut(i, level.getGameTime())) stopped++;
			}
		}
		return stopped;
	}

	/** Stops one running event by id. */
	public static boolean stop(long uid) {
		MinecraftServer current = server;
		if (current == null) return false;
		long now = current.overworld().getGameTime();
		synchronized (ACTIVE) {
			for (int i = 0; i < ACTIVE.size(); i++) {
				if (ACTIVE.get(i).uid() == uid) return fadeOut(i, now);
			}
		}
		return false;
	}

	/** Whether a content's event runs anywhere in this level's dimension (globally or in a zone). */
	public static boolean isActive(ServerLevel level, String content, String event) {
		String dimension = level.dimension().identifier().toString();
		synchronized (ACTIVE) {
			for (ActiveWeather weather : ACTIVE) {
				if (weather.dimension().equals(dimension) && weather.content().equals(content)
						&& weather.event().equals(event)) return true;
			}
		}
		return false;
	}

	/** The strongest intensity (0..1) of a content's event reaching this position, 0 when none does. */
	public static float intensityAt(ServerLevel level, BlockPos pos, String content, String event) {
		float best = 0;
		for (ActiveWeather weather : active()) {
			if (!weather.content().equals(content) || !weather.event().equals(event)) continue;
			DynamicWeatherEvent spec = event(weather);
			if (spec == null || !affects(level, weather, spec, pos)) continue;
			best = Math.max(best, weather.intensity(level.getGameTime()));
		}
		return best;
	}

	/** Every running event (a snapshot). */
	public static List<ActiveWeather> active() {
		synchronized (ACTIVE) {
			return List.copyOf(ACTIVE);
		}
	}

	/** The running server, or null (tests, offline previews). */
	public static @Nullable MinecraftServer server() {
		return server;
	}

	// ---- Queries used by DynamicWeatherContext ---------------------------------------------------------------------

	/** The latest state of an event (a zone that follows its entity moves). */
	public static ActiveWeather current(ActiveWeather weather) {
		synchronized (ACTIVE) {
			for (ActiveWeather active : ACTIVE) if (active.uid() == weather.uid()) return active;
		}
		return weather;
	}

	public static boolean affects(ServerLevel level, ActiveWeather weather, DynamicWeatherEvent event, BlockPos pos) {
		if (!weather.dimension().equals(level.dimension().identifier().toString())) return false;
		if (weather.zone() != null && !weather.zone().contains(pos.getX() + 0.5, pos.getZ() + 0.5)) return false;
		return matcher(event).biome(level.getBiome(pos));
	}

	public static boolean exposed(ServerLevel level, ActiveWeather weather, DynamicWeatherEvent event, Entity entity) {
		if (entity.level() != level || entity.isRemoved()) return false;
		BlockPos eyes = BlockPos.containing(entity.getEyePosition());
		return affects(level, weather, event, eyes) && level.canSeeSky(eyes);
	}

	public static List<ServerPlayer> exposedPlayers(ServerLevel level, ActiveWeather weather, DynamicWeatherEvent event) {
		List<ServerPlayer> result = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && exposed(level, weather, event, player)) result.add(player);
		}
		return result;
	}

	public static <T extends LivingEntity> List<T> exposedEntities(ServerLevel level, ActiveWeather weather,
			DynamicWeatherEvent event, Class<T> type) {
		Set<T> found = new LinkedHashSet<>();
		for (AABB box : searchBoxes(level, weather)) {
			for (T entity : level.getEntitiesOfClass(type, box, candidate -> exposed(level, weather, event, candidate))) {
				if (!(entity instanceof ServerPlayer player) || !player.isSpectator()) found.add(entity);
			}
		}
		return new ArrayList<>(found);
	}

	public static List<BlockPos> randomSurface(ServerLevel level, ActiveWeather weather, DynamicWeatherEvent event,
			int count, int range) {
		count = Math.clamp(count, 0, 256);
		range = Math.clamp(range, 1, 128);
		List<BlockPos> result = new ArrayList<>();
		RandomSource random = level.getRandom();
		List<ServerPlayer> players = level.players().stream().filter(player -> !player.isSpectator()).toList();
		ActiveWeather.Zone zone = weather.zone();
		if (zone == null && players.isEmpty()) return result;
		for (int attempt = 0; attempt < count * 3 && result.size() < count; attempt++) {
			double cx;
			double cz;
			int spread = range;
			if (zone != null) {
				cx = zone.x();
				cz = zone.z();
				spread = Math.min(range, (int) Math.ceil(zone.radius()));
			} else {
				ServerPlayer anchor = players.get(random.nextInt(players.size()));
				cx = anchor.getX();
				cz = anchor.getZ();
			}
			int x = (int) Math.floor(cx) + random.nextInt(spread * 2 + 1) - spread;
			int z = (int) Math.floor(cz) + random.nextInt(spread * 2 + 1) - spread;
			if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
			if (top < level.getMinY()) continue;
			BlockPos pos = new BlockPos(x, top, z);
			if (affects(level, weather, event, pos)) result.add(pos);
		}
		return result;
	}

	public static WorldgenRefs.BiomeMatcher matcher(DynamicWeatherEvent event) {
		return MATCHERS.computeIfAbsent(event, ignored -> WorldgenRefs.BiomeMatcher.of(event.where()));
	}

	public static @Nullable DynamicWeatherEvent event(ActiveWeather weather) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(weather.content());
		DynamicWeatherSpec spec = definition == null ? null : DynamicWeatherAccess.spec(definition);
		return spec == null ? null : spec.event(weather.event());
	}

	// ---- Engine ---------------------------------------------------------------------------------------------------

	private static long begin(ServerLevel level, String content, String eventId, int seconds,
			ActiveWeather.@Nullable Zone zone, boolean natural) {
		if (server == null) return -1;
		DynamicContentDefinition definition = DynamicContentCatalog.find(content);
		DynamicWeatherSpec spec = definition == null ? null : DynamicWeatherAccess.spec(definition);
		DynamicWeatherEvent event = spec == null ? null : spec.event(eventId);
		if (event == null) return -1;
		String dimension = level.dimension().identifier().toString();
		if (!matcher(event).dimension(dimension)) return -1;
		long now = level.getGameTime();
		long duration = seconds < 0 ? -1 : 20L * (seconds == 0
				? event.minSeconds() + level.getRandom().nextInt(event.maxSeconds() - event.minSeconds() + 1)
				: Math.min(seconds, DynamicWeatherEvent.MAX_SECONDS * 10));
		int fade = event.fadeTicks();
		if (duration > 0) fade = (int) Math.min(fade, duration / 2);
		long end = duration < 0 ? -1 : now + duration;
		synchronized (ACTIVE) {
			if (zone == null) {
				for (int i = 0; i < ACTIVE.size(); i++) {
					ActiveWeather running = ACTIVE.get(i);
					if (running.zone() == null && running.dimension().equals(dimension)
							&& running.content().equals(content) && running.event().equals(eventId)) {
						long extended = end < 0 || running.end() < 0 ? -1 : Math.max(running.end(), end);
						ACTIVE.set(i, running.withEnd(extended));
						changed = true;
						dirty = true;
						return running.uid();
					}
				}
			}
		}
		ActiveWeather weather;
		synchronized (ACTIVE) {
			if (ACTIVE.size() >= MAX_ACTIVE) return -1;
			weather = new ActiveWeather(nextUid++, content, eventId, dimension, now, end, fade, zone, natural);
			ACTIVE.add(weather);
		}
		changed = true;
		dirty = true;
		if (zone == null) applyVanilla(level, event, duration);
		announce(level, weather, event, true);
		DynamicBehaviorRegistry.weatherStarted(new DynamicWeatherContext(level, definition, event, weather));
		return weather.uid();
	}

	private static boolean fadeOut(int index, long now) {
		ActiveWeather weather = ACTIVE.get(index);
		long fadeEnd = now + Math.max(1, weather.fadeTicks());
		if (weather.end() >= 0 && weather.end() <= fadeEnd) return false;
		ACTIVE.set(index, weather.withEnd(fadeEnd));
		changed = true;
		dirty = true;
		return true;
	}

	private static void applyVanilla(ServerLevel level, DynamicWeatherEvent event, long duration) {
		if (event.vanilla() == DynamicWeatherEvent.Vanilla.KEEP || level != level.getServer().overworld()) return;
		int ticks = duration < 0 ? 24_000 : (int) Math.min(Integer.MAX_VALUE, duration);
		switch (event.vanilla()) {
			case CLEAR -> level.getServer().setWeatherParameters(ticks, 0, false, false);
			case RAIN -> level.getServer().setWeatherParameters(0, ticks, true, false);
			case THUNDER -> level.getServer().setWeatherParameters(0, ticks, true, true);
			default -> {
			}
		}
	}

	private static void announce(ServerLevel level, ActiveWeather weather, DynamicWeatherEvent event, boolean starting) {
		if (!event.announce()) return;
		Component message = Component.literal(event.displayName() + (starting ? " begins" : " ends"));
		for (ServerPlayer player : level.players()) {
			BlockPos at = player.blockPosition();
			if (weather.zone() != null && weather.zone().weight(player.getX(), player.getZ(), 32) <= 0) continue;
			if (!matcher(event).biome(level.getBiome(at))) continue;
			player.sendOverlayMessage(message);
		}
	}

	private static void tick(MinecraftServer current) {
		if (current != server) return;
		long started = System.nanoTime();
		long now = current.overworld().getGameTime();
		List<DynamicContentDefinition> definitions = DynamicContentCatalog.definitions();
		if (definitions != catalog) {
			catalog = definitions;
			naturals = null;
			MATCHERS.clear();
		}
		Map<String, ServerLevel> levels = new HashMap<>();
		for (ServerLevel level : current.getAllLevels()) levels.put(level.dimension().identifier().toString(), level);
		List<ActiveWeather> snapshot = active();
		for (ActiveWeather weather : snapshot) {
			ServerLevel level = levels.get(weather.dimension());
			DynamicContentDefinition definition = DynamicContentCatalog.find(weather.content());
			DynamicWeatherSpec spec = definition == null ? null : DynamicWeatherAccess.spec(definition);
			DynamicWeatherEvent event = spec == null ? null : spec.event(weather.event());
			if (level == null || event == null) {
				remove(weather.uid());
				continue;
			}
			if (weather.end() >= 0 && now >= weather.end()) {
				remove(weather.uid());
				announce(level, weather, event, false);
				DynamicBehaviorRegistry.weatherEnded(new DynamicWeatherContext(level, definition, event, weather));
				continue;
			}
			weather = follow(level, weather, now);
			if (weather.natural() && event.time() != DynamicWeatherEvent.Time.ANY && !window(level, event.time())) {
				stop(weather.uid());
			}
			long elapsed = now - weather.start();
			if (elapsed >= 0 && elapsed % event.tickInterval() == 0) callbacks(level, definition, event, weather);
		}
		if (now % 20 == 0) natural(current, levels, now);
		if (changed) {
			changed = false;
			broadcast(current);
		}
		if (dirty) {
			dirty = false;
			save();
		}
		tickNanos += System.nanoTime() - started;
		ticks++;
	}

	private static ActiveWeather follow(ServerLevel level, ActiveWeather weather, long now) {
		ActiveWeather.Zone zone = weather.zone();
		if (zone == null || zone.entity() == null || (now - weather.start()) % 20 != 0) return weather;
		Entity entity = level.getEntity(zone.entity());
		if (entity == null || entity.isRemoved()) return weather;
		double dx = entity.getX() - zone.x();
		double dz = entity.getZ() - zone.z();
		boolean moved = dx * dx + dz * dz > 16 || entity.getId() != zone.entityId();
		ActiveWeather next = weather.withZone(zone.at(entity.getX(), entity.getY(), entity.getZ(), entity.getId()));
		synchronized (ACTIVE) {
			for (int i = 0; i < ACTIVE.size(); i++) {
				if (ACTIVE.get(i).uid() == weather.uid()) ACTIVE.set(i, next);
			}
		}
		if (moved) {
			changed = true;
			if (dx * dx + dz * dz > 256) dirty = true;
		}
		return next;
	}

	private static void callbacks(ServerLevel level, DynamicContentDefinition definition, DynamicWeatherEvent event,
			ActiveWeather weather) {
		DynamicWeatherContext context = new DynamicWeatherContext(level, definition, event, weather);
		DynamicBehaviorRegistry.weatherTick(context);
		if (!DynamicBehaviorRegistry.implementsCallback(definition, WeatherExposureBehavior.class)) return;
		for (LivingEntity entity : exposedEntities(level, weather, event, LivingEntity.class)) {
			DynamicBehaviorRegistry.weatherExposed(context, entity);
		}
	}

	private static List<AABB> searchBoxes(ServerLevel level, ActiveWeather weather) {
		List<AABB> boxes = new ArrayList<>();
		ActiveWeather.Zone zone = weather.zone();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) continue;
			AABB box = player.getBoundingBox().inflate(EXPOSURE_RANGE, level.getHeight(), EXPOSURE_RANGE);
			if (zone != null) {
				AABB zoneBox = new AABB(zone.x() - zone.radius(), level.getMinY(), zone.z() - zone.radius(),
						zone.x() + zone.radius(), level.getMaxY() + 1, zone.z() + zone.radius());
				if (!zoneBox.intersects(box)) continue;
				box = box.intersect(zoneBox);
			}
			boolean merged = false;
			for (int i = 0; i < boxes.size(); i++) {
				if (boxes.get(i).intersects(box)) {
					boxes.set(i, boxes.get(i).minmax(box));
					merged = true;
					break;
				}
			}
			if (!merged) boxes.add(box);
		}
		return boxes;
	}

	private static void natural(MinecraftServer current, Map<String, ServerLevel> levels, long now) {
		if (naturals == null) {
			List<Natural> found = new ArrayList<>();
			for (DynamicContentDefinition definition : catalog) {
				DynamicWeatherSpec spec = DynamicWeatherAccess.spec(definition);
				if (spec == null) continue;
				for (DynamicWeatherEvent event : spec.events()) {
					if (event.chancePerDay() > 0) found.add(new Natural(definition, event));
				}
			}
			naturals = List.copyOf(found);
		}
		if (naturals.isEmpty()) return;
		for (Map.Entry<String, ServerLevel> entry : levels.entrySet()) {
			String dimension = entry.getKey();
			ServerLevel level = entry.getValue();
			if (level.players().isEmpty()) continue;
			boolean busy = false;
			synchronized (ACTIVE) {
				for (ActiveWeather weather : ACTIVE) busy |= weather.natural() && weather.dimension().equals(dimension);
			}
			if (busy) continue;
			for (Natural natural : naturals) {
				DynamicWeatherEvent event = natural.event();
				if (!matcher(event).dimension(dimension) || !window(level, event.time())
						|| !condition(level, event.requires())) continue;
				double chance = 1 - Math.pow(1 - event.chancePerDay(), 20.0 / 24_000.0);
				if (level.getRandom().nextDouble() >= chance) continue;
				begin(level, natural.definition().name(), event.id(), 0, null, true);
				break;
			}
		}
	}

	static boolean window(ServerLevel level, DynamicWeatherEvent.Time time) {
		return switch (time) {
			case ANY -> true;
			case DAY -> level.isBrightOutside();
			case NIGHT -> level.isDarkOutside();
		};
	}

	private static boolean condition(ServerLevel level, DynamicWeatherEvent.Condition condition) {
		return switch (condition) {
			case ANY -> true;
			case CLEAR -> !level.isRaining();
			case RAIN -> level.isRaining() && !level.isThundering();
			case THUNDER -> level.isThundering();
		};
	}

	private static void remove(long uid) {
		synchronized (ACTIVE) {
			ACTIVE.removeIf(weather -> weather.uid() == uid);
		}
		changed = true;
		dirty = true;
	}

	private static void broadcast(MinecraftServer current) {
		WeatherStatePayload payload = new WeatherStatePayload(active());
		for (ServerPlayer player : current.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, WeatherStatePayload.TYPE)) ServerPlayNetworking.send(player, payload);
		}
	}

	private static void send(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, WeatherStatePayload.TYPE)) {
			ServerPlayNetworking.send(player, new WeatherStatePayload(active()));
		}
	}

	private static void load(MinecraftServer current) {
		server = current;
		file = current.getWorldPath(LevelResource.ROOT).resolve("little-chemistry").resolve("weather.json");
		catalog = List.of();
		naturals = null;
		synchronized (ACTIVE) {
			ACTIVE.clear();
			nextUid = 1;
			if (!Files.isRegularFile(file)) return;
			try {
				JsonObject root = GSON.fromJson(Files.readString(file), JsonObject.class);
				nextUid = root.has("nextUid") ? root.get("nextUid").getAsLong() : 1;
				JsonArray active = root.has("active") ? root.getAsJsonArray("active") : new JsonArray();
				for (JsonElement element : active) {
					try {
						ActiveWeather weather = ActiveWeather.fromJson(element.getAsJsonObject());
						ACTIVE.add(weather);
						nextUid = Math.max(nextUid, weather.uid() + 1);
					} catch (RuntimeException bad) {
						LittleChemistry.LOGGER.warn("Skipping an unreadable weather entry {}", element, bad);
					}
				}
			} catch (IOException | RuntimeException failure) {
				LittleChemistry.LOGGER.warn("Could not read {}; starting without invented weather", file, failure);
			}
		}
		changed = true;
	}

	private static void save() {
		Path target = file;
		if (target == null) return;
		JsonObject root = new JsonObject();
		root.addProperty("nextUid", nextUid);
		JsonArray array = new JsonArray();
		for (ActiveWeather weather : active()) array.add(weather.toJson());
		root.add("active", array);
		try {
			Files.createDirectories(target.getParent());
			Path temporary = target.resolveSibling("weather.json.tmp");
			Files.writeString(temporary, GSON.toJson(root));
			Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			LittleChemistry.LOGGER.warn("Could not save {}", target, failure);
		}
	}

	/** Average server cost per tick in microseconds since start. */
	static double microsPerTick() {
		return ticks == 0 ? 0 : tickNanos / 1000.0 / ticks;
	}
}
