package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * The link engine: every {@link RealmLink} declared by realms (their spec's links) or added by hosts and commands
 * ({@code little-chemistry/realm-links.json}), indexed by the level each exit is in. Box and height exits are checked
 * once per server tick for players in levels that have exits (levels without exits cost one map lookup); use exits on
 * block use; portal exits when a frame is lit and entered; API exits when code asks.
 *
 * <p>An exit fires when a traveller comes into it (they must leave and come back to use it again), so arriving inside
 * the way back does not bounce anyone; a traveller placed by a link may use the next one only after the link's
 * cooldown.</p>
 */
public final class RealmLinks {
	private static final String FILE = "realm-links.json";
	/** Links added by hosts and commands, by id. */
	private static final Map<String, RealmLink> HOST = new LinkedHashMap<>();
	private static final Map<String, BiPredicate<Entity, RealmLink>> CONDITIONS = new ConcurrentHashMap<>();
	private static @Nullable Path file;
	private static @Nullable MinecraftServer loadedFor;
	private static volatile @Nullable Index index;

	/** One way out of a level: a link going forward, or the way back of a two-way link. */
	record Way(RealmLink link, RealmExit exit, String from, String to, DynamicRealmArrival arrival, boolean back) {
		String key() {
			return link.id() + (back ? "#back" : "");
		}
	}

	private record Index(Map<String, List<Way>> byLevel, Map<String, RealmLink> byId) {
	}

	/** Per traveller: which exits they are in, since when they are in them, the level, and cooldowns. */
	private static final class Traveller {
		String level = "";
		long enteredLevel;
		final Set<String> inside = new HashSet<>();
		final Map<String, Long> insideSince = new HashMap<>();
		final Map<String, Long> cooldownUntil = new HashMap<>();
		boolean settle = true;
		long seen;
	}

	/** Ticks a traveller is kept after it was last near a linked exit (its cooldowns are kept until they end). */
	private static final int FORGET_TICKS = 1200;

	private static final Map<UUID, Traveller> TRAVELLERS = new HashMap<>();

	private RealmLinks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RealmLinks::tick);
		UseBlockCallback.EVENT.register(RealmLinks::useBlock);
	}

	static synchronized void reset() {
		HOST.clear();
		TRAVELLERS.clear();
		file = null;
		loadedFor = null;
		index = null;
	}

	static void invalidate() {
		index = null;
	}

	/** Registers a named condition hosts and links can use ({@link RealmCondition#check}). */
	public static void registerCondition(String name, BiPredicate<Entity, RealmLink> condition) {
		CONDITIONS.put(name, condition);
	}

	// ---- host links

	private static synchronized void ensureLoaded(MinecraftServer server) {
		if (loadedFor == server) return;
		loadedFor = server;
		HOST.clear();
		file = RealmFiles.file(server, FILE);
		index = null;
		if (!Files.isRegularFile(file)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			for (JsonElement element : root.getAsJsonArray("links")) {
				try {
					RealmLink link = RealmJson.decodeLink(element.getAsJsonObject());
					HOST.put(link.id(), link);
				} catch (RuntimeException broken) {
					RealmFiles.LOGGER.error("Skipping a realm link that does not load: {}", broken.getMessage());
				}
			}
		} catch (IOException | RuntimeException failure) {
			RealmFiles.LOGGER.error("Could not read realm links from {}", file, failure);
		}
	}

	private static void save() {
		if (file == null) return;
		JsonObject root = new JsonObject();
		JsonArray links = new JsonArray();
		for (RealmLink link : HOST.values()) links.add(RealmJson.encodeLink(link));
		root.add("links", links);
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			RealmFiles.LOGGER.warn("Could not save realm links", failure);
		}
	}

	static synchronized void put(MinecraftServer server, RealmLink link) {
		ensureLoaded(server);
		if (link.from().equals("self") || link.to().equals("self")) {
			throw new IllegalArgumentException("A world link names both levels (self is only for a realm's own links)");
		}
		if (link.id().contains("/")) throw new IllegalArgumentException("Host link ids have no '/': " + link.id());
		HOST.put(link.id(), link);
		save();
		index = null;
	}

	static synchronized boolean remove(MinecraftServer server, String id) {
		ensureLoaded(server);
		boolean removed = HOST.remove(id) != null;
		if (removed) {
			save();
			index = null;
		}
		return removed;
	}

	static synchronized List<RealmLink> hostLinks(MinecraftServer server) {
		ensureLoaded(server);
		return List.copyOf(HOST.values());
	}

	/** Every live link (realm and host links, {@code self} resolved). */
	static List<RealmLink> all(MinecraftServer server) {
		return List.copyOf(index(server).byId().values());
	}

	static @Nullable RealmLink find(MinecraftServer server, String id) {
		return index(server).byId().get(id);
	}

	private static Index index(MinecraftServer server) {
		Index current = index;
		if (current != null && loadedFor == server) return current;
		synchronized (RealmLinks.class) {
			ensureLoaded(server);
			Map<String, List<Way>> byLevel = new HashMap<>();
			Map<String, RealmLink> byId = new LinkedHashMap<>();
			for (DynamicContentDefinition realm : DynamicDimensions.realms()) {
				String level = RealmDefinitions.levelKey(realm.name()).identifier().toString();
				for (RealmLink declared : realm.dimension().links()) byId.put(realm.name() + "/" + declared.id(), declared.resolve(level, realm.name()));
			}
			byId.putAll(HOST);
			for (RealmLink link : byId.values()) {
				byLevel.computeIfAbsent(link.from(), key -> new ArrayList<>())
						.add(new Way(link, link.exit(), link.from(), link.to(), link.arrival(), false));
				if (link.twoWay() && link.backExit() != null) {
					byLevel.computeIfAbsent(link.to(), key -> new ArrayList<>()).add(new Way(link, link.backExit(), link.to(),
							link.from(), link.backArrival() == null ? DynamicRealmArrival.returnPoint() : link.backArrival(), true));
				}
			}
			current = new Index(byLevel, byId);
			index = current;
			return current;
		}
	}

	// ---- travel

	/**
	 * Sends {@code entity} through link {@code id} (its forward way when it stands in the link's source level, its way
	 * back when in the destination of a two-way link; {@code id#back} only the way back), checking the link's
	 * condition. API entry for behaviors and hosts; works for every exit kind.
	 */
	public static boolean travel(Entity entity, String id) {
		if (!(entity.level() instanceof ServerLevel level)) return false;
		Index current = index(level.getServer());
		boolean backOnly = id.endsWith("#back");
		RealmLink link = current.byId().get(backOnly ? id.substring(0, id.length() - "#back".length()) : id);
		if (link == null) return false;
		String here = level.dimension().identifier().toString();
		Way way = null;
		if (!backOnly && link.from().equals(here)) way = new Way(link, link.exit(), link.from(), link.to(), link.arrival(), false);
		else if (link.twoWay() && link.to().equals(here)) {
			way = new Way(link, link.backExit() == null ? RealmExit.api() : link.backExit(), link.to(), link.from(),
					link.backArrival() == null ? DynamicRealmArrival.returnPoint() : link.backArrival(), true);
		}
		if (way == null || !allowed(entity, way, level.getServer().getTickCount(), false)) return false;
		return go(entity, way, null);
	}

	private static boolean go(Entity entity, Way way, @Nullable BlockPos near) {
		if (!(entity.level() instanceof ServerLevel from)) return false;
		ServerLevel to = from.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(way.to())));
		if (to == null) return false;
		TeleportTransition transition = RealmTravel.transition(entity, from, to, way.arrival(), near);
		if (transition == null) return false;
		consume(entity, way.link().condition());
		Entity moved = entity.teleport(transition);
		if (moved == null) return false;
		long now = from.getServer().getTickCount();
		synchronized (TRAVELLERS) {
			Traveller state = TRAVELLERS.computeIfAbsent(moved.getUUID(), key -> new Traveller());
			state.cooldownUntil.put(way.link().id(), now + way.link().condition().cooldown());
			state.settle = true;
		}
		return true;
	}

	/** Called after any realm arrival: the traveller's exits are re-read without firing. */
	static void arrived(ServerPlayer player) {
		synchronized (TRAVELLERS) {
			TRAVELLERS.computeIfAbsent(player.getUUID(), key -> new Traveller()).settle = true;
		}
	}

	private static boolean allowed(Entity entity, Way way, long now, boolean automatic) {
		RealmCondition condition = way.link().condition();
		if (!(entity instanceof Player) && !condition.entities()) return false;
		if (entity instanceof Player player && player.isSpectator()) return false;
		synchronized (TRAVELLERS) {
			Traveller state = TRAVELLERS.get(entity.getUUID());
			Long until = state == null ? null : state.cooldownUntil.get(way.link().id());
			if (until != null && now < until) return false;
		}
		if (condition.sneaking() != null && entity.isShiftKeyDown() != condition.sneaking()) return false;
		if (condition.tag() != null && !entity.entityTags().contains(condition.tag())) return false;
		if (condition.item() != null && held(entity, condition.item()) == null) return false;
		if (condition.chance() < 1F && entity.getRandom().nextFloat() >= condition.chance()) return false;
		if (condition.check() != null) {
			BiPredicate<Entity, RealmLink> check = CONDITIONS.get(condition.check());
			if (check == null) {
				RealmFiles.LOGGER.warn("Realm link {} names unknown condition {}", way.link().id(), condition.check());
				return false;
			}
			try {
				if (!check.test(entity, way.link())) return false;
			} catch (RuntimeException failure) {
				RealmFiles.LOGGER.warn("Realm link condition {} failed", condition.check(), failure);
				return false;
			}
		}
		return true;
	}

	private static @Nullable ItemStack held(Entity entity, String item) {
		if (!(entity instanceof Player player)) return null;
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			if (!stack.isEmpty() && matchesItem(stack, item)) return stack;
		}
		return null;
	}

	static boolean matchesItem(ItemStack stack, String item) {
		Identifier content = stack.get(DynamicContentObjects.CONTENT_ID);
		if (item.startsWith("content:")) return content != null && content.getPath().equals(item.substring("content:".length()));
		if (content != null) return false;
		Identifier id = Identifier.tryParse(item);
		return id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
	}

	private static void consume(Entity entity, RealmCondition condition) {
		if (!condition.consume() || condition.item() == null || !(entity instanceof Player player)) return;
		if (player.getAbilities().instabuild) return;
		ItemStack stack = held(entity, condition.item());
		if (stack != null) stack.shrink(1);
	}

	// ---- automatic exits

	private static void tick(MinecraftServer server) {
		if (DynamicDimensions.server() != server) return;
		Index current = index(server);
		if (current.byLevel().isEmpty()) return;
		long started = System.nanoTime();
		long now = server.getTickCount();
		List<Runnable> departures = new ArrayList<>();
		for (ServerLevel level : server.getAllLevels()) {
			List<Way> ways = current.byLevel().get(level.dimension().identifier().toString());
			if (ways == null) continue;
			for (ServerPlayer player : level.players()) check(player, level, ways, now, departures);
			for (Way way : ways) {
				if (!way.link().condition().entities() || !way.exit().kind().boxed() || way.exit().kind() == RealmExit.Kind.USE) continue;
				AABB box = box(way.exit()).inflate(way.exit().kind() == RealmExit.Kind.TOUCH ? 0.06 : 0);
				for (Entity entity : level.getEntities((Entity) null, box, entity -> !(entity instanceof Player) && entity.isAlive()
						&& !entity.isPassenger())) {
					check(entity, level, List.of(way), now, departures);
				}
			}
		}
		for (Runnable departure : departures) departure.run();
		if (now % FORGET_TICKS == 0) forget(now);
		DynamicDimensions.STATS.linkTicks++;
		DynamicDimensions.STATS.linkNanos += System.nanoTime() - started;
	}

	private static void forget(long now) {
		synchronized (TRAVELLERS) {
			TRAVELLERS.values().removeIf(state -> now - state.seen > FORGET_TICKS
					&& state.cooldownUntil.values().stream().allMatch(until -> until <= now));
		}
	}

	private static void check(Entity entity, ServerLevel level, List<Way> ways, long now, List<Runnable> departures) {
		Traveller state;
		synchronized (TRAVELLERS) {
			state = TRAVELLERS.computeIfAbsent(entity.getUUID(), key -> new Traveller());
		}
		state.seen = now;
		String here = level.dimension().identifier().toString();
		if (!state.level.equals(here)) {
			state.level = here;
			state.enteredLevel = now;
			state.inside.clear();
			state.insideSince.clear();
			state.settle = true;
		}
		Set<String> nowInside = new HashSet<>();
		for (Way way : ways) {
			if (in(entity, way.exit(), now - state.enteredLevel)) nowInside.add(way.key());
		}
		if (state.settle) {
			// Just arrived: whatever exits the traveller stands in count as already used.
			state.settle = false;
			state.inside.clear();
			state.inside.addAll(nowInside);
			state.insideSince.clear();
			return;
		}
		state.insideSince.keySet().retainAll(nowInside);
		for (Way way : ways) {
			String key = way.key();
			if (!nowInside.contains(key)) continue;
			if (state.inside.contains(key) && !state.insideSince.containsKey(key)) continue; // already fired or refused
			state.insideSince.putIfAbsent(key, now);
			if (now - state.insideSince.get(key) < way.exit().dwell()) continue;
			state.insideSince.remove(key);
			if (!allowed(entity, way, now, true)) continue;
			departures.add(() -> go(entity, way, null));
			break;
		}
		state.inside.clear();
		state.inside.addAll(nowInside);
	}

	private static boolean in(Entity entity, RealmExit exit, long ticksHere) {
		return switch (exit.kind()) {
			case ENTER -> entity.getBoundingBox().intersects(box(exit));
			case TOUCH -> entity.getBoundingBox().inflate(0.06).intersects(box(exit));
			case BELOW -> entity.getY() < exit.y();
			case ABOVE -> entity.getY() > exit.y();
			case TIMER -> ticksHere >= exit.ticks();
			default -> false;
		};
	}

	private static AABB box(RealmExit exit) {
		return new AABB(exit.x1(), exit.y1(), exit.z1(), exit.x2() + 1, exit.y2() + 1, exit.z2() + 1);
	}

	private static InteractionResult useBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (!(level instanceof ServerLevel server) || hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
			return InteractionResult.PASS;
		}
		Index current = index(server.getServer());
		List<Way> ways = current.byLevel().get(level.dimension().identifier().toString());
		if (ways == null) return InteractionResult.PASS;
		BlockPos pos = hit.getBlockPos();
		for (Way way : ways) {
			RealmExit exit = way.exit();
			if (exit.kind() != RealmExit.Kind.USE) continue;
			if (pos.getX() < exit.x1() || pos.getX() > exit.x2() || pos.getY() < exit.y1() || pos.getY() > exit.y2()
					|| pos.getZ() < exit.z1() || pos.getZ() > exit.z2()) continue;
			if (!allowed(player, way, server.getServer().getTickCount(), false)) continue;
			server.getServer().execute(() -> go(player, way, null));
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	// ---- portal exits

	/** Portal exits of links leaving {@code level} (lit by their activation item like realm portals). */
	static List<Way> portalWays(ServerLevel level) {
		List<Way> ways = index(level.getServer()).byLevel().get(level.dimension().identifier().toString());
		if (ways == null) return List.of();
		List<Way> result = new ArrayList<>();
		for (Way way : ways) if (way.exit().kind() == RealmExit.Kind.PORTAL && !way.back()) result.add(way);
		return result;
	}

	/** Where a lit link portal sends {@code entity}; a two-way link's return portal sends it back. */
	static @Nullable TeleportTransition portalDestination(ServerLevel current, Entity entity, String linkKey, BlockPos position,
			net.minecraft.core.Direction.Axis axis) {
		boolean back = linkKey.endsWith("#back");
		String id = back ? linkKey.substring(0, linkKey.length() - "#back".length()) : linkKey;
		RealmLink link = index(current.getServer()).byId().get(id);
		if (link == null) return null;
		String target = back ? link.from() : link.to();
		DynamicRealmArrival arrival = back ? (link.backArrival() == null ? DynamicRealmArrival.returnPoint() : link.backArrival())
				: link.arrival();
		ServerLevel to = current.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(target)));
		if (to == null) return null;
		Way way = new Way(link, back ? RealmExit.api() : link.exit(), back ? link.to() : link.from(), target, arrival, back);
		if (!allowed(entity, way, current.getServer().getTickCount(), false)) return null;
		TeleportTransition transition = RealmTravel.transition(entity, current, to, arrival,
				arrival.kind() == DynamicRealmArrival.Kind.SAFE && arrival.x() == 0 && arrival.z() == 0 ? position : null);
		// After the transition (which remembers where the entity stands): come back beside the portal, not inside it.
		if (transition != null && arrival.kind() != DynamicRealmArrival.Kind.RETURN) {
			RealmReturns.remember(entity, current, RealmReturns.levelName(to.dimension()), RealmPortals.beside(current, position, axis));
		}
		if (transition == null || back || !link.twoWay() || link.backExit() != null || link.exit().portal() == null) {
			return transition;
		}
		// A two-way portal link: arrive beside a return portal (built once, near the arrival).
		return RealmPortals.withReturnPortal(transition, link);
	}
}
