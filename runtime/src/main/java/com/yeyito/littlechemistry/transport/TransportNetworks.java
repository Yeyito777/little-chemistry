package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The cached transport graphs of one level. A conduit that is not in a network builds one by a breadth-first walk over
 * loaded conduits of its medium; placing, breaking, loading, or unloading a conduit or a neighbour (and any catalog
 * change) drops the networks touching it, and the next tick rebuilds them. Each tick moves charge, every 5 ticks
 * fluids, every 10 ticks items; nothing searches the world per tick.
 */
public final class TransportNetworks {
	static final int MAX_CONDUITS = 32_768;
	static final int FLUID_INTERVAL = 5;
	static final int ITEM_INTERVAL = 10;
	static final int RELOAD_CHECK_TICKS = 100;
	private static final Map<ServerLevel, TransportNetworks> LEVELS = new WeakHashMap<>();

	private final ServerLevel level;
	@SuppressWarnings("unchecked")
	private final Long2ObjectOpenHashMap<TransportNetwork>[] members = new Long2ObjectOpenHashMap[] {
			new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>()};
	private final List<TransportNetwork> networks = new ArrayList<>();
	private @Nullable Object catalogSeen;
	/** Nanoseconds spent in the last tick and summed since the last stats read, for measurement. */
	long lastTickNanos;
	long sampledNanos;
	long sampledTicks;
	/** Network builds and their total nanoseconds since the last stats read. */
	long builds;
	long buildNanos;
	/** Connection re-checks (after a neighbour or catalog change / on the unloaded-neighbour timer) and neighbour updates. */
	long linkChecksDirty;
	long linkChecksTimed;
	long neighborUpdates;
	long lookups;

	private TransportNetworks(ServerLevel level) {
		this.level = level;
	}

	public static synchronized TransportNetworks of(ServerLevel level) {
		return LEVELS.computeIfAbsent(level, TransportNetworks::new);
	}

	public static synchronized @Nullable TransportNetworks existing(ServerLevel level) {
		return LEVELS.get(level);
	}

	public static synchronized void clear() {
		LEVELS.clear();
	}

	public static void tickLevel(ServerLevel level) {
		TransportNetworks networks = existing(level);
		if (networks != null) networks.tick();
	}

	public int networkCount() {
		return networks.size();
	}

	/** Networks, conduits, endpoints, and the mean network tick in microseconds since the previous call. */
	public String stats() {
		int conduits = 0;
		int endpoints = 0;
		for (TransportNetwork network : networks) {
			if (!network.valid) continue;
			conduits += network.conduits.length;
			endpoints += network.endpoints.length;
		}
		double mean = sampledTicks == 0 ? 0 : sampledNanos / 1000.0 / sampledTicks;
		String text = String.format(java.util.Locale.ROOT,
				"%d networks, %d conduits, %d endpoints; network tick mean %.1f us over %d ticks (last %.1f us);"
						+ " %d rebuilds (%.1f us each); %d link checks after changes, %d timed; %d neighbour updates; %d network lookups",
				networks.size(), conduits, endpoints, mean, sampledTicks, lastTickNanos / 1000.0,
				builds, builds == 0 ? 0.0 : buildNanos / 1000.0 / builds, linkChecksDirty, linkChecksTimed, neighborUpdates, lookups);
		lookups = 0;
		linkChecksDirty = 0;
		linkChecksTimed = 0;
		neighborUpdates = 0;
		sampledNanos = 0;
		sampledTicks = 0;
		builds = 0;
		buildNanos = 0;
		return text;
	}

	public @Nullable TransportNetwork networkAt(BlockPos position, DynamicTransportMedium medium) {
		TransportNetwork network = members[medium.ordinal()].get(position.asLong());
		return network != null && network.valid ? network : null;
	}

	/** The network containing a conduit, building it when missing. */
	public @Nullable TransportNetwork ensure(BlockPos position, DynamicTransportMedium medium) {
		checkCatalog();
		TransportNetwork existing = members[medium.ordinal()].get(position.asLong());
		if (existing != null && existing.valid) return existing;
		long started = System.nanoTime();
		TransportNetwork built = build(position, medium);
		if (built != null) {
			builds++;
			buildNanos += System.nanoTime() - started;
		}
		return built;
	}

	/** A block at or beside {@code position} changed: drop every network that might include or touch it. */
	public void invalidateAround(BlockPos position) {
		for (DynamicTransportMedium medium : DynamicTransportMedium.values()) {
			Long2ObjectOpenHashMap<TransportNetwork> map = members[medium.ordinal()];
			if (map.isEmpty()) continue;
			drop(map.get(position.asLong()));
			for (Direction direction : Direction.values()) drop(map.get(position.relative(direction).asLong()));
		}
	}

	public void invalidateAll() {
		for (TransportNetwork network : networks) network.valid = false;
		networks.clear();
		for (Long2ObjectOpenHashMap<TransportNetwork> map : members) map.clear();
	}

	private void drop(@Nullable TransportNetwork network) {
		if (network == null || !network.valid) return;
		network.valid = false;
		Long2ObjectOpenHashMap<TransportNetwork> map = members[network.medium.ordinal()];
		for (long member : network.conduits) if (map.get(member) == network) map.remove(member);
	}

	private void checkCatalog() {
		Object catalog = DynamicContentCatalog.definitions();
		if (catalog != catalogSeen) {
			catalogSeen = catalog;
			invalidateAll();
		}
	}

	void tick() {
		long started = System.nanoTime();
		checkCatalog();
		long time = level.getGameTime();
		boolean anyInvalid = false;
		for (int index = 0; index < networks.size(); index++) {
			TransportNetwork network = networks.get(index);
			if (!network.valid) {
				anyInvalid = true;
				continue;
			}
			if (network.unloaded != null && (time + index) % RELOAD_CHECK_TICKS == 0 && anyLoaded(network.unloaded)) {
				drop(network);
				anyInvalid = true;
				continue;
			}
			long moved = -1;
			switch (network.medium) {
				case ENERGY -> moved = TransportFlow.energy(network);
				case FLUID -> {
					if ((time + index) % FLUID_INTERVAL == 0) moved = TransportFlow.fluid(network, FLUID_INTERVAL);
				}
				case ITEM -> {
					if ((time + index) % ITEM_INTERVAL == 0) moved = TransportFlow.items(network, ITEM_INTERVAL);
				}
			}
			if (moved >= 0) {
				network.lastMoved = moved;
				if (moved > 0) network.lastActiveTick = time;
			}
		}
		if (anyInvalid) networks.removeIf(network -> !network.valid);
		lastTickNanos = System.nanoTime() - started;
		sampledNanos += lastTickNanos;
		sampledTicks++;
	}

	private boolean anyLoaded(long[] positions) {
		for (long position : positions) if (level.isLoaded(BlockPos.of(position))) return true;
		return false;
	}

	private @Nullable TransportNetwork build(BlockPos start, DynamicTransportMedium medium) {
		if (conduitRate(start, medium) <= 0) return null;
		LongArrayList conduits = new LongArrayList();
		LongOpenHashSet visited = new LongOpenHashSet();
		Map<String, TransportNetwork.Endpoint> endpoints = new LinkedHashMap<>();
		LongOpenHashSet unloaded = new LongOpenHashSet();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(start.immutable());
		visited.add(start.asLong());
		long rate = Long.MAX_VALUE;
		while (!queue.isEmpty() && conduits.size() < MAX_CONDUITS) {
			BlockPos position = queue.removeFirst();
			long conduitRate = conduitRate(position, medium);
			if (conduitRate <= 0) continue;
			DynamicContentDefinition definition = conduitDefinition(position, medium);
			boolean extract = definition != null && extracting(position, definition.transport().conduit());
			conduits.add(position.asLong());
			rate = Math.min(rate, conduitRate);
			for (Direction direction : Direction.values()) {
				BlockPos neighbor = position.relative(direction);
				if (!level.isLoaded(neighbor)) {
					unloaded.add(neighbor.asLong());
					continue;
				}
				Direction face = direction.getOpposite();
				HostConduit hostConduit = HostConduit.LOOKUP.find(level, neighbor, null);
				if (hostConduit != null) {
					if (hostConduit.medium() == medium && visited.add(neighbor.asLong())) queue.add(neighbor);
					continue;
				}
				if (level.getBlockEntity(neighbor) instanceof DynamicBlockEntity generated) {
					DynamicContentDefinition other = TransportStorages.definition(generated);
					DynamicTransportSpec spec = other == null ? null : other.transport();
					if (spec != null && spec.isNetworkedConduit(medium)) {
						if (visited.add(neighbor.asLong())) queue.add(neighbor);
						continue;
					}
					if (spec != null && spec.conduit() != null && spec.conduit().kind() == DynamicConduitKind.BELT) {
						if (medium == DynamicTransportMedium.ITEM) {
							addEndpoint(endpoints, neighbor, face, DynamicPortMode.IN, null, ItemStorage.SIDED);
						}
						continue;
					}
					if (spec != null && spec.conduit() == null) {
						DynamicTransportPort port = spec.port(medium, face, TransportStorages.facing(generated, other));
						if (port != null) {
							// An open extract valve drains a two-way tank or inventory instead of filling it.
							DynamicPortMode mode = extract && port.mode() == DynamicPortMode.BOTH ? DynamicPortMode.OUT : port.mode();
							addEndpoint(endpoints, neighbor, face, mode,
									medium == DynamicTransportMedium.ENERGY ? generated : null, lookup(medium));
							continue;
						}
						if (medium == DynamicTransportMedium.ENERGY
								|| medium == DynamicTransportMedium.FLUID && spec.tank() != null
								|| medium == DynamicTransportMedium.ITEM && spec.hasItemPorts()) continue;
					}
					if (medium == DynamicTransportMedium.ENERGY) continue;
				} else if (medium == DynamicTransportMedium.ENERGY) {
					HostCharge host = HostCharge.LOOKUP.find(level, neighbor, face);
					if (host != null) {
						String key = "e" + neighbor.asLong();
						if (!endpoints.containsKey(key)) {
							endpoints.put(key, new TransportNetwork.Endpoint(neighbor.immutable(), face, host.mode(), null,
									null, BlockApiCache.create(HostCharge.LOOKUP, level, neighbor)));
						}
					}
					continue;
				}
				BlockApiLookup<? extends Storage<?>, Direction> lookup = lookup(medium);
				if (lookup.find(level, neighbor, face) == null) continue;
				addEndpoint(endpoints, neighbor, face, extract ? DynamicPortMode.OUT : DynamicPortMode.IN, null, lookup);
			}
		}
		TransportNetwork network = new TransportNetwork(medium, conduits.toLongArray(),
				endpoints.values().toArray(TransportNetwork.Endpoint[]::new), rate == Long.MAX_VALUE ? 0 : rate);
		Long2ObjectOpenHashMap<TransportNetwork> map = members[medium.ordinal()];
		for (long member : network.conduits) {
			drop(map.get(member));
			map.put(member, network);
		}
		if (!unloaded.isEmpty()) network.unloaded = unloaded.toLongArray();
		networks.add(network);
		return network;
	}

	/** Whether a pipe segment pulls from what it touches: its own valve when set, else the definition's default. */
	private boolean extracting(BlockPos position, DynamicConduit conduit) {
		if (conduit.kind() != DynamicConduitKind.PIPE) return false;
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity generated) {
			int override = generated.transport().extractOverride();
			if (override >= 0) return override == 1;
		}
		return conduit.extract();
	}

	private void addEndpoint(Map<String, TransportNetwork.Endpoint> endpoints, BlockPos position, Direction face,
			DynamicPortMode mode, @Nullable DynamicBlockEntity generated,
			@Nullable BlockApiLookup<? extends Storage<?>, Direction> lookup) {
		if (generated != null) {
			// Energy reaches the block's buffer whatever face: one entry per block, IN and OUT faces combine to BOTH.
			String key = "e" + position.asLong();
			TransportNetwork.Endpoint previous = endpoints.get(key);
			if (previous != null && previous.mode() != mode) mode = DynamicPortMode.BOTH;
			endpoints.put(key, new TransportNetwork.Endpoint(position.immutable(), face, mode, generated, null));
			return;
		}
		String key = position.asLong() + "/" + face.ordinal() + "/" + mode.ordinal();
		if (endpoints.containsKey(key)) return;
		BlockApiCache<? extends Storage<?>, Direction> cache = lookup == null ? null : BlockApiCache.create(lookup, level, position);
		endpoints.put(key, new TransportNetwork.Endpoint(position.immutable(), face, mode, null, cache));
	}

	private static BlockApiLookup<? extends Storage<?>, Direction> lookup(DynamicTransportMedium medium) {
		return medium == DynamicTransportMedium.ITEM ? ItemStorage.SIDED : FluidStorage.SIDED;
	}

	/** The rate of the networked conduit of that medium at a position (generated or the host's own), or 0 for none. */
	private long conduitRate(BlockPos position, DynamicTransportMedium medium) {
		if (!level.isLoaded(position)) return 0;
		DynamicContentDefinition definition = conduitDefinition(position, medium);
		if (definition != null) return Math.max(1, definition.transport().conduit().rate());
		HostConduit host = HostConduit.LOOKUP.find(level, position, null);
		return host != null && host.medium() == medium ? host.rate() : 0;
	}

	/**
	 * Builds the networks of conduits beside {@code position} that have none (the next tick moves through them). Cheap
	 * when they exist: one map lookup per side.
	 */
	public void keepAround(BlockPos position, DynamicTransportMedium medium) {
		Long2ObjectOpenHashMap<TransportNetwork> map = members[medium.ordinal()];
		for (Direction direction : Direction.values()) {
			BlockPos neighbor = position.relative(direction);
			TransportNetwork network = map.get(neighbor.asLong());
			if (network != null && network.valid) continue;
			if (!level.isLoaded(neighbor) || conduitRate(neighbor, medium) <= 0) continue;
			lookups++;
			ensure(neighbor, medium);
		}
	}

	private @Nullable DynamicContentDefinition conduitDefinition(BlockPos position, DynamicTransportMedium medium) {
		if (!level.isLoaded(position) || !(level.getBlockEntity(position) instanceof DynamicBlockEntity generated)) return null;
		DynamicContentDefinition definition = TransportStorages.definition(generated);
		return definition != null && definition.transport() != null && definition.transport().isNetworkedConduit(medium)
				? definition : null;
	}

	/** Moves between storages without ever moving a block's contents back into itself. */
	static long move(List<TransportNetwork.Endpoint> from, List<TransportNetwork.Endpoint> to, long budget, int rotation) {
		if (from.isEmpty() || to.isEmpty() || budget <= 0) return 0;
		long moved = 0;
		for (int i = 0; i < from.size() && moved < budget; i++) {
			TransportNetwork.Endpoint source = from.get(Math.floorMod(i + rotation, from.size()));
			Storage<?> sourceStorage = storage(source);
			if (sourceStorage == null) continue;
			for (int j = 0; j < to.size() && moved < budget; j++) {
				TransportNetwork.Endpoint target = to.get(Math.floorMod(j + rotation, to.size()));
				if (target.position().equals(source.position())) continue;
				Storage<?> targetStorage = storage(target);
				if (targetStorage == null) continue;
				moved += moveRaw(sourceStorage, targetStorage, budget - moved);
			}
		}
		return moved;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static long moveRaw(Storage from, Storage to, long amount) {
		return StorageUtil.move(from, to, variant -> true, amount, null);
	}

	static @Nullable Storage<?> storage(TransportNetwork.Endpoint endpoint) {
		if (endpoint.cache() == null) return null;
		return endpoint.cache().find(endpoint.face());
	}
}
