package com.yeyito.littlechemistry.plain;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlainBlock;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.mixin.plain.PlainBlockStateAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Plain generated blocks: a pool of {@link #SLOTS} pre-registered carriers with no block entity, bound at runtime to
 * the definitions whose block declares {@code withPlain(...)}. This is the API generators and behaviors use:
 * {@link #state} turns a definition and a state name into the block state to place, {@link #set} switches a placed
 * block's state (light changes are rate-limited), {@link #placed} reads a placed one back.
 *
 * <p>Vanilla caches light emission, hardness, occlusion and random ticking on each block state when the game starts;
 * binding a definition to a slot rewrites those caches on the slot's 32 states, so lighting, culling and mining read the
 * bound definition at no per-call cost. Placed blocks name only their carrier: blocks of a deleted definition turn into
 * air as their chunks load (or at once, if loaded).</p>
 */
public final class PlainBlocks {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("little_chemistry/plain");
	/** Namespace of the carriers (kept so placed blocks in existing worlds load). */
	public static final String NAMESPACE = "little_chemistry";
	/**
	 * Carriers in the pool. Each adds 32 block states (8 named states x 4 facings); measured cost per 1024 carriers is
	 * in the README (registry/startup, server and client memory, network registry sync).
	 */
	public static final int SLOTS = Integer.getInteger("littlechemistry.plainSlots", 1024);
	/** Light-level-changing state switches applied per level per tick; the rest wait their turn (latest wins). */
	public static final int LIGHT_CHANGES_PER_TICK = Integer.getInteger("littlechemistry.plainLightChangesPerTick", 128);
	private static final PlainCarrierBlock[] CARRIERS = new PlainCarrierBlock[SLOTS];
	private static volatile DynamicContentDefinition[] bound = new DynamicContentDefinition[SLOTS];
	private static final Map<ServerLevel, LightQueue> LIGHT_QUEUES = new WeakHashMap<>();
	private static volatile @Nullable MinecraftServer server;
	private static volatile boolean catalogReady;
	private static final Deque<SweepChunk> SWEEP = new ArrayDeque<>();
	private static final long SWEEP_BUDGET_NANOS = 3_000_000L;
	private static long lightApplied;
	private static long lightDeferred;

	private record SweepChunk(ServerLevel level, long chunk) {
	}

	private PlainBlocks() {
	}

	public static void register() {
		long registerStart = System.nanoTime();
		for (int slot = 0; slot < SLOTS; slot++) {
			ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, net.minecraft.resources.Identifier.fromNamespaceAndPath(NAMESPACE, "plain_" + slot));
			CARRIERS[slot] = Registry.register(BuiltInRegistries.BLOCK, key, new PlainCarrierBlock(slot,
					BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.STONE).strength(1.5F, 6.0F)
							.dynamicShape().noLootTable().sound(SoundType.STONE)));
		}
		LOGGER.info("Registered {} plain block carriers ({} block states) in {} ms", SLOTS,
				SLOTS * 32, (System.nanoTime() - registerStart) / 1_000_000);
		ServerLifecycleEvents.SERVER_STARTING.register(started -> {
			server = started;
			catalogReady = false;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			catalogReady = false;
			synchronized (SWEEP) {
				SWEEP.clear();
			}
			synchronized (LIGHT_QUEUES) {
				LIGHT_QUEUES.clear();
			}
		});
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (catalogReady && !generated && hasUnbound(chunk)) {
				synchronized (SWEEP) {
					SWEEP.addFirst(new SweepChunk(level, chunk.getPos().pack()));
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(PlainBlocks::serverTick);
		PlainCommands.register();
	}

	public static PlainCarrierBlock carrier(int slot) {
		return CARRIERS[slot];
	}

	/** The definition bound to a carrier slot, or null. */
	public static @Nullable DynamicContentDefinition bound(int slot) {
		DynamicContentDefinition[] current = bound;
		return slot >= 0 && slot < current.length ? current[slot] : null;
	}

	/** Whether {@code definition} places as a plain block (declares one and holds a carrier). */
	public static boolean isPlain(@Nullable DynamicContentDefinition definition) {
		return spec(definition) != null;
	}

	private static @Nullable DynamicPlainBlock spec(@Nullable DynamicContentDefinition definition) {
		if (definition == null || definition.block() == null) return null;
		DynamicPlainBlock plain = definition.block().plain();
		return plain == null || plain.slot() < 0 || plain.slot() >= SLOTS ? null : plain;
	}

	static @Nullable DynamicPlainState plainState(@Nullable DynamicContentDefinition definition, BlockState state) {
		DynamicPlainBlock plain = definition == null || definition.block() == null ? null : definition.block().plain();
		return plain == null ? null : plain.state(state.getValue(PlainCarrierBlock.VARIANT));
	}

	// ---- binding

	/** Rebinds slots after every catalog change, on whichever side owns the catalog, and refreshes state caches. */
	public static void rebind(List<DynamicContentDefinition> definitions) {
		if (SLOTS == 0 || CARRIERS[0] == null) return;
		DynamicContentDefinition[] previous = bound;
		DynamicContentDefinition[] next = new DynamicContentDefinition[SLOTS];
		for (DynamicContentDefinition definition : definitions) {
			DynamicPlainBlock plain = spec(definition);
			if (plain != null && next[plain.slot()] == null) next[plain.slot()] = definition;
		}
		bound = next;
		boolean sweep = false;
		for (int slot = 0; slot < SLOTS; slot++) {
			if (previous[slot] == next[slot]) continue;
			refreshStates(CARRIERS[slot], next[slot]);
			if (previous[slot] != null && (next[slot] == null || !next[slot].name().equals(previous[slot].name()))) {
				sweep = true;
			}
		}
		MinecraftServer running = server;
		if (running == null) return;
		if (!catalogReady) {
			catalogReady = true;
			sweep = true;
		}
		if (sweep) running.execute(() -> sweepLoaded(running));
	}

	public static void clear() {
		rebind(List.of());
	}

	/** Rewrites what vanilla cached on the slot's block states from the newly bound definition. */
	static void refreshStates(PlainCarrierBlock carrier, @Nullable DynamicContentDefinition definition) {
		for (BlockState state : carrier.getStateDefinition().getPossibleStates()) {
			DynamicPlainState plain = plainState(definition, state);
			PlainBlockStateAccessor cache = (PlainBlockStateAccessor) state;
			if (plain == null) {
				cache.littleChemistry$setLightEmission(0);
				cache.littleChemistry$setDestroySpeed(1.5F);
				cache.littleChemistry$setRequiresCorrectToolForDrops(false);
			} else {
				cache.littleChemistry$setLightEmission(plain.lightFor(definition.block()));
				cache.littleChemistry$setDestroySpeed(plain.hardnessFor(definition.block()));
				cache.littleChemistry$setRequiresCorrectToolForDrops(definition.block().requiresCorrectTool());
			}
			state.initCache();
		}
	}

	/** True when the definition's behavior source opts into this callback (read once at binding). */
	static boolean supports(DynamicContentDefinition definition, DynamicBehaviorCapability capability) {
		return DynamicBehaviorSource.supports(definition.behaviorSource(), capability);
	}

	// ---- the API for generators, behaviors, and commands

	/** A placed plain block read back. */
	public record Placed(DynamicContentDefinition definition, String state, Direction facing) {
	}

	/** The block state of {@code definition} in its first (default) state facing north, or null if it is not plain. */
	public static @Nullable BlockState state(@Nullable DynamicContentDefinition definition) {
		return state(definition, Map.of());
	}

	/** The block state of {@code definition} in the named state facing north, or null if it is not plain. */
	public static @Nullable BlockState state(@Nullable DynamicContentDefinition definition, String stateName) {
		return state(definition, Map.of("state", stateName));
	}

	/**
	 * The block state to place for {@code definition} with properties {@code state=<name>} (default its first state) and
	 * {@code facing=north|east|south|west} (default north; it matters only for blocks that turn to face the player).
	 * Null when the definition is not a plain block. Throws IllegalArgumentException naming the valid values for an
	 * unknown property or value. Pure and thread-safe (worldgen threads may call it).
	 */
	public static @Nullable BlockState state(@Nullable DynamicContentDefinition definition, Map<String, String> properties) {
		DynamicPlainBlock plain = spec(definition);
		if (plain == null) return null;
		int index = 0;
		Direction facing = Direction.NORTH;
		for (Map.Entry<String, String> entry : properties.entrySet()) {
			String value = entry.getValue() == null ? "" : entry.getValue().toLowerCase(Locale.ROOT);
			switch (entry.getKey()) {
				case "state", "variant" -> {
					index = plain.index(value);
					if (index < 0) {
						throw new IllegalArgumentException("Plain block " + definition.name() + " has no state '" + value
								+ "'; its states are " + plain.names());
					}
				}
				case "facing" -> {
					facing = Direction.byName(value);
					if (facing == null || facing.getAxis().isVertical()) {
						throw new IllegalArgumentException("Plain block facing must be north, east, south, or west, got '"
								+ entry.getValue() + "'");
					}
				}
				default -> throw new IllegalArgumentException("Plain block " + definition.name() + " has no property '"
						+ entry.getKey() + "'; it has state=" + plain.names() + " and facing=[north, east, south, west]");
			}
		}
		return CARRIERS[plain.slot()].defaultBlockState().setValue(PlainCarrierBlock.VARIANT, index)
				.setValue(PlainCarrierBlock.FACING, facing);
	}

	/** The named states of a plain definition in order (first is the default); empty when it is not plain. */
	public static List<String> stateNames(@Nullable DynamicContentDefinition definition) {
		DynamicPlainBlock plain = spec(definition);
		return plain == null ? List.of() : plain.names();
	}

	/** Every property {@link #state} accepts with its values; empty when the definition is not plain. */
	public static Map<String, List<String>> properties(@Nullable DynamicContentDefinition definition) {
		DynamicPlainBlock plain = spec(definition);
		if (plain == null) return Map.of();
		Map<String, List<String>> result = new LinkedHashMap<>();
		result.put("state", plain.names());
		result.put("facing", List.of("north", "east", "south", "west"));
		return result;
	}

	/** What a placed block state is, when it is a bound plain block. */
	public static @Nullable Placed placed(BlockState state) {
		if (!(state.getBlock() instanceof PlainCarrierBlock carrier)) return null;
		DynamicContentDefinition definition = carrier.definition();
		DynamicPlainState plain = plainState(definition, state);
		return plain == null ? null : new Placed(definition, plain.name(), state.getValue(PlainCarrierBlock.FACING));
	}

	/** The bound definition of a placed plain block state, or null. */
	public static @Nullable DynamicContentDefinition definition(BlockState state) {
		return state.getBlock() instanceof PlainCarrierBlock carrier ? carrier.definition() : null;
	}

	/** Average top colour (ARGB) of a placed plain block state; 0 when it is not a bound plain block. */
	public static int mapColor(BlockState state) {
		DynamicContentDefinition definition = definition(state);
		return definition == null ? 0 : PlainLooks.topColor(definition, state.getValue(PlainCarrierBlock.VARIANT));
	}

	/** Average top colour (ARGB) of a plain definition's named state, bound or not (previews); 0 if unknown. */
	public static int mapColor(DynamicContentDefinition definition, String stateName) {
		DynamicPlainBlock plain = definition.block() == null ? null : definition.block().plain();
		int index = plain == null ? -1 : plain.index(stateName);
		return index < 0 ? 0 : PlainLooks.topColor(definition, index);
	}

	/** The state name of the plain block at {@code position}, or null when it is not one. */
	public static @Nullable String get(BlockGetter level, BlockPos position) {
		Placed placed = placed(level.getBlockState(position));
		return placed == null ? null : placed.state();
	}

	/**
	 * Switches the plain block at {@code position} to the named state (server side). A switch that changes its light
	 * level is applied at once while this tick's light budget lasts ({@link #LIGHT_CHANGES_PER_TICK} per level), else on
	 * a following tick (the latest request for a block wins). Returns false when it was deferred; throws for a block
	 * that is not plain or a state it lacks.
	 */
	public static boolean set(Level level, BlockPos position, String stateName) {
		BlockState current = level.getBlockState(position);
		if (!(current.getBlock() instanceof PlainCarrierBlock carrier) || carrier.definition() == null) {
			throw new IllegalArgumentException("No plain block at " + position.toShortString());
		}
		DynamicContentDefinition definition = carrier.definition();
		DynamicPlainBlock plain = definition.block().plain();
		int index = plain.index(stateName);
		if (index < 0) {
			throw new IllegalArgumentException("Plain block " + definition.name() + " has no state '" + stateName
					+ "'; its states are " + plain.names());
		}
		BlockState next = current.setValue(PlainCarrierBlock.VARIANT, index);
		if (next == current) return true;
		if (level.isClientSide() || next.getLightEmission() == current.getLightEmission()) {
			level.setBlock(position, next, Block.UPDATE_ALL);
			return true;
		}
		LightQueue queue;
		synchronized (LIGHT_QUEUES) {
			queue = LIGHT_QUEUES.computeIfAbsent((ServerLevel) level, ignored -> new LightQueue());
		}
		if (queue.usedThisTick < LIGHT_CHANGES_PER_TICK && !queue.pending.containsKey(position.asLong())) {
			queue.usedThisTick++;
			lightApplied++;
			level.setBlock(position, next, Block.UPDATE_ALL);
			return true;
		}
		queue.pending.remove(position.asLong());
		queue.pending.put(position.asLong(), index);
		lightDeferred++;
		return false;
	}

	/** Item placement of a plain definition: its default state, turned toward the player when it faces them. */
	public static @Nullable BlockState placementState(@Nullable DynamicContentDefinition definition, BlockPlaceContext context) {
		DynamicPlainBlock plain = spec(definition);
		if (plain == null) return null;
		Direction facing = definition.block().facesPlayer() ? context.getHorizontalDirection().getOpposite() : Direction.NORTH;
		return state(definition, Map.of("facing", facing.getSerializedName()));
	}

	private static final class LightQueue {
		int usedThisTick;
		final LinkedHashMap<Long, Integer> pending = new LinkedHashMap<>();
	}

	static String stats() {
		int used = 0;
		for (DynamicContentDefinition definition : bound) if (definition != null) used++;
		int pending = 0;
		synchronized (LIGHT_QUEUES) {
			for (LightQueue queue : LIGHT_QUEUES.values()) pending += queue.pending.size();
		}
		return String.format(Locale.ROOT, "plain carriers: %d bound of %d; light switches applied %d, deferred %d, "
				+ "waiting %d (budget %d/tick/level); %d block states in the game", used, SLOTS, lightApplied, lightDeferred, pending,
				LIGHT_CHANGES_PER_TICK, Block.BLOCK_STATE_REGISTRY.size());
	}

	// ---- server tick: light queue and cleanup

	private static void serverTick(MinecraftServer running) {
		List<Map.Entry<ServerLevel, LightQueue>> queues;
		synchronized (LIGHT_QUEUES) {
			queues = new ArrayList<>(LIGHT_QUEUES.entrySet());
		}
		for (Map.Entry<ServerLevel, LightQueue> entry : queues) {
			LightQueue queue = entry.getValue();
			queue.usedThisTick = 0;
			var iterator = queue.pending.entrySet().iterator();
			BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
			while (iterator.hasNext() && queue.usedThisTick < LIGHT_CHANGES_PER_TICK) {
				var pending = iterator.next();
				iterator.remove();
				position.set(BlockPos.getX(pending.getKey()), BlockPos.getY(pending.getKey()), BlockPos.getZ(pending.getKey()));
				ServerLevel level = entry.getKey();
				if (!level.isLoaded(position)) continue;
				BlockState current = level.getBlockState(position);
				if (!(current.getBlock() instanceof PlainCarrierBlock carrier) || carrier.definition() == null
						|| carrier.definition().block().plain().state(pending.getValue()) == null) continue;
				BlockState next = current.setValue(PlainCarrierBlock.VARIANT, pending.getValue());
				if (next == current) continue;
				level.setBlock(position, next, Block.UPDATE_ALL);
				queue.usedThisTick++;
				lightApplied++;
			}
		}
		sweepTick();
	}

	private static boolean unbound(BlockState state) {
		return state.getBlock() instanceof PlainCarrierBlock carrier && carrier.definition() == null;
	}

	private static boolean hasUnbound(LevelChunk chunk) {
		for (LevelChunkSection section : chunk.getSections()) {
			if (section != null && !section.hasOnlyAir() && section.maybeHas(PlainBlocks::unbound)) return true;
		}
		return false;
	}

	private static void sweepLoaded(MinecraftServer running) {
		for (ServerLevel level : running.getAllLevels()) {
			List<LevelChunk> loaded = new ArrayList<>();
			level.getChunkSource().chunkMap.forEachReadyToSendChunk(loaded::add);
			synchronized (SWEEP) {
				for (LevelChunk chunk : loaded) SWEEP.addLast(new SweepChunk(level, chunk.getPos().pack()));
			}
		}
	}

	private static void sweepTick() {
		long started = System.nanoTime();
		while (System.nanoTime() - started < SWEEP_BUDGET_NANOS) {
			SweepChunk next;
			synchronized (SWEEP) {
				next = SWEEP.pollFirst();
			}
			if (next == null) return;
			LevelChunk chunk = next.level().getChunkSource().getChunkNow(
					net.minecraft.world.level.ChunkPos.getX(next.chunk()), net.minecraft.world.level.ChunkPos.getZ(next.chunk()));
			if (chunk != null) revertUnbound(next.level(), chunk);
		}
	}

	/** Turns plain blocks whose definition is gone into air. */
	static int revertUnbound(ServerLevel level, LevelChunk chunk) {
		int reverted = 0;
		LevelChunkSection[] sections = chunk.getSections();
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section == null || section.hasOnlyAir() || !section.maybeHas(PlainBlocks::unbound)) continue;
			int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
			for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
				if (!unbound(section.getBlockState(x, y, z))) continue;
				position.set(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
				level.setBlock(position, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				reverted++;
			}
		}
		if (reverted > 0) {
			LOGGER.info("Removed {} plain blocks of deleted inventions in chunk {}", reverted, chunk.getPos());
		}
		return reverted;
	}

	/** Every registered carrier (client model registration). */
	public static List<PlainCarrierBlock> carriers() {
		return List.of(CARRIERS);
	}

	/** Loaded definition lookup for commands: content name to definition. */
	static @Nullable DynamicContentDefinition find(String name) {
		return DynamicContentCatalog.find(name);
	}
}
