package com.yeyito.littlechemistry.crafting.display;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server half of the items shown lying on crafting tables and on workstations' crafting grids. Changes are collected
 * during a tick and sent once at its end to the players who see the chunk; a player who is sent a chunk gets its grids
 * right after it. Only clients that understand {@link TableItemsPayload} are sent anything, so older clients keep
 * working (they just don't show the items).
 */
public final class TableDisplaySync {
	private record Key(ResourceKey<Level> dimension, long pos) {
		static Key of(Level level, BlockPos pos) {
			return new Key(level.dimension(), pos.asLong());
		}
	}

	private static final Set<Key> dirtyTables = new HashSet<>();
	private static final Set<DynamicBlockEntity> dirtyWorkstations = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<Key, ServerLevel> removedWorkstations = new HashMap<>();
	/** What the players who see a grid were last sent; no entry means no items. */
	private static final Map<Key, List<TableItemsPayload.Slot>> sent = new HashMap<>();
	/** Positions of crafting tables holding items, by dimension and chunk. */
	private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<LongOpenHashSet>> tableChunks = new HashMap<>();
	private static @Nullable AiCraftingManager indexed;

	private TableDisplaySync() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(TableItemsPayload.TYPE, TableItemsPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(TableDisplaySync::flush);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	/** A shared crafting table's grid changed or the table was removed. */
	public static void tableChanged(AiCraftingManager.TableKey key) {
		dirtyTables.add(new Key(key.dimension(), key.packedPos()));
	}

	/** Something on a generated block changed; only its grid items matter here. Server thread only (not worldgen). */
	public static void workstationChanged(DynamicBlockEntity entity) {
		if (entity.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()
				&& entity.assemblyOffset().equals(BlockPos.ZERO)) {
			dirtyWorkstations.add(entity);
		}
	}

	/** A generated block entity was removed (broken, replaced, or its chunk unloaded). */
	public static void workstationRemoved(DynamicBlockEntity entity) {
		if (entity.getLevel() instanceof ServerLevel level && level.getServer().isSameThread()
				&& entity.assemblyOffset().equals(BlockPos.ZERO)) {
			Key key = Key.of(level, entity.getBlockPos());
			dirtyWorkstations.remove(entity);
			if (sent.containsKey(key)) removedWorkstations.put(key, level);
		}
	}

	/** Right after {@code player} was sent {@code chunk}: the grids in it. */
	public static void chunkSent(ServerPlayer player, ServerLevel level, LevelChunk chunk) {
		if (!ServerPlayNetworking.canSend(player, TableItemsPayload.TYPE)) return;
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager != null && manager.belongsTo(level)) {
			index(manager);
			Long2ObjectOpenHashMap<LongOpenHashSet> chunks = tableChunks.get(level.dimension());
			LongOpenHashSet positions = chunks == null ? null : chunks.get(chunk.getPos().pack());
			if (positions != null) {
				for (long packed : positions) {
					Key key = new Key(level.dimension(), packed);
					List<TableItemsPayload.Slot> items = tableItems(manager, key);
					if (items.isEmpty()) continue;
					remember(key, items, dirtyTables.contains(key));
					ServerPlayNetworking.send(player, new TableItemsPayload(BlockPos.of(packed), items));
				}
			}
		}
		for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
			if (!(blockEntity instanceof DynamicBlockEntity entity) || !entity.assemblyOffset().equals(BlockPos.ZERO)) {
				continue;
			}
			List<TableItemsPayload.Slot> items = workstationItems(entity);
			if (items.isEmpty()) continue;
			remember(Key.of(level, entity.getBlockPos()), items, dirtyWorkstations.contains(entity));
			ServerPlayNetworking.send(player, new TableItemsPayload(entity.getBlockPos(), items));
		}
	}

	/** A chunk send knows what this player sees, not what the others were sent: only fill in a grid nobody was sent. */
	private static void remember(Key key, List<TableItemsPayload.Slot> items, boolean pending) {
		if (!pending) sent.putIfAbsent(key, items);
	}

	private static void flush(MinecraftServer server) {
		if (dirtyTables.isEmpty() && dirtyWorkstations.isEmpty() && removedWorkstations.isEmpty()) return;
		AiCraftingManager manager = AiCraftingManager.active();
		if (!dirtyTables.isEmpty()) {
			if (manager != null) {
				index(manager);
				for (Key key : dirtyTables) {
					ServerLevel level = server.getLevel(key.dimension());
					if (level == null || !manager.belongsTo(level)) continue;
					List<TableItemsPayload.Slot> items = tableItems(manager, key);
					indexTable(key, !items.isEmpty());
					publish(level, key, items);
				}
			}
			dirtyTables.clear();
		}
		if (!dirtyWorkstations.isEmpty()) {
			List<DynamicBlockEntity> changed = new ArrayList<>(dirtyWorkstations);
			dirtyWorkstations.clear();
			for (DynamicBlockEntity entity : changed) {
				if (entity.isRemoved() || !(entity.getLevel() instanceof ServerLevel level)) continue;
				publish(level, Key.of(level, entity.getBlockPos()), workstationItems(entity));
			}
		}
		if (!removedWorkstations.isEmpty()) {
			Map<Key, ServerLevel> removed = new HashMap<>(removedWorkstations);
			removedWorkstations.clear();
			removed.forEach((key, level) -> {
				BlockPos pos = BlockPos.of(key.pos());
				// An unloaded chunk has nobody watching it: forget the grid without loading anything.
				if (!level.isLoaded(pos)) {
					sent.remove(key);
					return;
				}
				if (level.getBlockEntity(pos) instanceof DynamicBlockEntity entity && !entity.isRemoved()) {
					publish(level, key, workstationItems(entity));
				} else {
					publish(level, key, List.of());
				}
			});
		}
	}

	private static void publish(ServerLevel level, Key key, List<TableItemsPayload.Slot> items) {
		if (same(sent.get(key), items)) return;
		if (items.isEmpty()) sent.remove(key);
		else sent.put(key, items);
		BlockPos pos = BlockPos.of(key.pos());
		TableItemsPayload payload = new TableItemsPayload(pos, items);
		for (ServerPlayer player : PlayerLookup.tracking(level, pos)) {
			if (ServerPlayNetworking.canSend(player, TableItemsPayload.TYPE)) ServerPlayNetworking.send(player, payload);
		}
	}

	/** Same items as last sent; no entry and no items are the same. */
	static boolean same(@Nullable List<TableItemsPayload.Slot> previous, List<TableItemsPayload.Slot> current) {
		if (previous == null) return current.isEmpty();
		if (previous.size() != current.size()) return false;
		for (int index = 0; index < current.size(); index++) {
			TableItemsPayload.Slot a = previous.get(index);
			TableItemsPayload.Slot b = current.get(index);
			if (a.slot() != b.slot() || !ItemStack.matches(a.stack(), b.stack())) return false;
		}
		return true;
	}

	/** Non-empty slots of a grid, copied (a payload is encoded later, off the server thread). */
	static List<TableItemsPayload.Slot> slots(List<ItemStack> stacks, int @Nullable [] slotIndexes) {
		List<TableItemsPayload.Slot> items = new ArrayList<>();
		int count = slotIndexes == null ? stacks.size() : slotIndexes.length;
		for (int index = 0; index < count; index++) {
			int slot = slotIndexes == null ? index : slotIndexes[index];
			if (slot < 0 || slot >= stacks.size()) continue;
			ItemStack stack = stacks.get(slot);
			if (!stack.isEmpty()) items.add(new TableItemsPayload.Slot(slot, stack.copyWithCount(1)));
		}
		return items;
	}

	private static List<TableItemsPayload.Slot> tableItems(AiCraftingManager manager, Key key) {
		return slots(manager.tableItems(new AiCraftingManager.TableKey(key.dimension(), key.pos())), null);
	}

	private static List<TableItemsPayload.Slot> workstationItems(DynamicBlockEntity entity) {
		DynamicContentDefinition definition = entity.workstationDefinition();
		GridDisplayLayout.Grid grid = definition == null ? null : GridDisplayLayout.workstationGrid(definition.workstation());
		if (grid == null || entity.isEmpty()) return List.of();
		List<ItemStack> stacks = new ArrayList<>(entity.getContainerSize());
		for (int slot = 0; slot < entity.getContainerSize(); slot++) stacks.add(entity.getItem(slot));
		return slots(stacks, grid.slots());
	}

	private static void index(AiCraftingManager manager) {
		if (indexed == manager) return;
		indexed = manager;
		tableChunks.clear();
		manager.forEachTableWithItems(key -> indexTable(new Key(key.dimension(), key.packedPos()), true));
	}

	private static void indexTable(Key key, boolean holdsItems) {
		long chunk = ChunkPos.pack(BlockPos.getX(key.pos()) >> 4, BlockPos.getZ(key.pos()) >> 4);
		Long2ObjectOpenHashMap<LongOpenHashSet> chunks = tableChunks.get(key.dimension());
		if (holdsItems) {
			if (chunks == null) tableChunks.put(key.dimension(), chunks = new Long2ObjectOpenHashMap<>());
			chunks.computeIfAbsent(chunk, ignored -> new LongOpenHashSet()).add(key.pos());
			return;
		}
		LongOpenHashSet positions = chunks == null ? null : chunks.get(chunk);
		if (positions != null && positions.remove(key.pos()) && positions.isEmpty()) chunks.remove(chunk);
	}

	private static void clear() {
		dirtyTables.clear();
		dirtyWorkstations.clear();
		removedWorkstations.clear();
		sent.clear();
		tableChunks.clear();
		indexed = null;
	}
}
