package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.content.DynamicBlockAssembly;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyCell;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockOrientation;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout.Box;
import com.yeyito.littlechemistry.crafting.display.GridDisplayLayout.Placement;
import com.yeyito.littlechemistry.crafting.display.TableItemsPayload;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the items left in crafting tables (and in workstations' crafting grids) lying flat on the block's top, within
 * {@link #RANGE} blocks. The server sends each grid ({@link TableItemsPayload}); entries are dropped with their chunk.
 */
public final class TableItemsClient {
	static final double RANGE = 32.0;
	/** Model render states are refreshed this often (ticks) even when nothing changed, e.g. after a resource reload. */
	private static final int REFRESH_TICKS = 20;
	private static final Placement[] CRAFTING_TABLE = GridDisplayLayout.place(GridDisplayLayout.CRAFTING_TABLE,
			GridDisplayLayout.CRAFTING_TABLE_TOP, Direction.SOUTH);
	private static final Long2ObjectOpenHashMap<Entry> ENTRIES = new Long2ObjectOpenHashMap<>();
	private static final Long2ObjectOpenHashMap<LongOpenHashSet> BY_CHUNK = new Long2ObjectOpenHashMap<>();
	private static final BlockPos.MutableBlockPos LIGHT_POS = new BlockPos.MutableBlockPos();
	private static @Nullable ClientLevel entriesLevel;
	private static List<DynamicContentDefinition> seenCatalog = List.of();

	private TableItemsClient() {
	}

	private static final class Entry {
		final BlockPos pos;
		final int[] slots;
		final ItemStack[] stacks;
		final ItemStackRenderState[] states;
		long refreshedAt;
		boolean fresh = true;
		/** Placement index per item, for {@link #layoutDefinition} and {@link #layoutState}. */
		int[] placementOf;
		@Nullable Placement[] placements;
		@Nullable DynamicContentDefinition layoutDefinition;
		@Nullable BlockState layoutState;

		Entry(BlockPos pos, List<TableItemsPayload.Slot> items) {
			this.pos = pos;
			slots = new int[items.size()];
			stacks = new ItemStack[items.size()];
			states = new ItemStackRenderState[items.size()];
			placementOf = new int[items.size()];
			for (int index = 0; index < items.size(); index++) {
				slots[index] = items.get(index).slot();
				stacks[index] = items.get(index).stack();
				states[index] = new ItemStackRenderState();
			}
		}
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(TableItemsPayload.TYPE, (payload, context) -> accept(payload));
		ClientChunkEvents.CHUNK_UNLOAD.register(TableItemsClient::chunkUnloaded);
		LevelRenderEvents.COLLECT_SUBMITS.register(TableItemsClient::render);
		ClientDisconnect.register(TableItemsClient::clear);
	}

	static void accept(TableItemsPayload payload) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != entriesLevel) {
			clear();
			entriesLevel = level;
		}
		long pos = payload.pos().asLong();
		long chunk = ChunkPos.pack(payload.pos());
		if (payload.items().isEmpty()) {
			if (ENTRIES.remove(pos) != null) {
				LongOpenHashSet positions = BY_CHUNK.get(chunk);
				if (positions != null && positions.remove(pos) && positions.isEmpty()) BY_CHUNK.remove(chunk);
			}
			return;
		}
		ENTRIES.put(pos, new Entry(payload.pos(), payload.items()));
		BY_CHUNK.computeIfAbsent(chunk, ignored -> new LongOpenHashSet()).add(pos);
	}

	private static void chunkUnloaded(ClientLevel level, LevelChunk chunk) {
		if (level != entriesLevel) return;
		LongOpenHashSet positions = BY_CHUNK.remove(chunk.getPos().pack());
		if (positions != null) for (long pos : positions) ENTRIES.remove(pos);
	}

	private static void clear() {
		ENTRIES.clear();
		BY_CHUNK.clear();
		entriesLevel = null;
	}

	/** Grids held, for diagnostics and tests. */
	public static int entryCount() {
		return ENTRIES.size();
	}

	private static void render(LevelRenderContext context) {
		if (ENTRIES.isEmpty()) return;
		Minecraft client = Minecraft.getInstance();
		ClientLevel level = client.level;
		if (level == null || level != entriesLevel) {
			clear();
			return;
		}
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		boolean catalogChanged = catalog != seenCatalog;
		seenCatalog = catalog;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		SubmitNodeCollector nodes = context.submitNodeCollector();
		long time = level.getGameTime();
		for (Entry entry : ENTRIES.values()) {
			double dx = entry.pos.getX() + 0.5 - camera.x;
			double dy = entry.pos.getY() + 0.5 - camera.y;
			double dz = entry.pos.getZ() + 0.5 - camera.z;
			if (dx * dx + dy * dy + dz * dz > RANGE * RANGE) continue;
			Placement[] placements = placements(level, entry);
			if (placements == null) continue;
			boolean refresh = entry.fresh || catalogChanged || time - entry.refreshedAt >= REFRESH_TICKS
					|| time < entry.refreshedAt;
			if (refresh) {
				// Spread over the interval, so grids that arrived together do not all refresh in one frame.
				entry.refreshedAt = entry.fresh ? time - Math.floorMod(entry.pos.hashCode(), REFRESH_TICKS) : time;
				entry.fresh = false;
			}
			for (int index = 0; index < entry.stacks.length; index++) {
				int placementIndex = entry.placementOf[index];
				if (placementIndex < 0) continue;
				Placement placement = placements[placementIndex];
				ItemStackRenderState state = entry.states[index];
				if (refresh || state.isAnimated()) {
					client.getItemModelResolver().updateForTopItem(state, entry.stacks[index], ItemDisplayContext.FIXED,
							level, null, (int) entry.pos.asLong() + entry.slots[index]);
				}
				if (state.isEmpty()) continue;
				double x = entry.pos.getX() + placement.x();
				double y = entry.pos.getY() + placement.y();
				double z = entry.pos.getZ() + placement.z();
				LIGHT_POS.set(x, y + 0.05, z);
				int light = LightCoordsUtil.getLightCoords(level, LIGHT_POS);
				LIGHT_POS.move(Direction.UP);
				light = LightCoordsUtil.max(light, LightCoordsUtil.getLightCoords(level, LIGHT_POS));
				submit(poseStack, nodes, state, x - camera.x, y - camera.y, z - camera.z, placement, light);
			}
		}
	}

	private static void submit(PoseStack poseStack, SubmitNodeCollector nodes, ItemStackRenderState state, double x,
			double y, double z, Placement placement, int light) {
		poseStack.pushPose();
		poseStack.translate(x, y, z);
		poseStack.rotateDegrees(Axis.YP, placement.yaw() + 180.0F);
		// Lying flat with its front (the display transform's -Z side) up and its top toward south; the extra half turn
		// above points the top north before the placement's own turn.
		poseStack.rotateDegrees(Axis.XP, 90.0F);
		poseStack.scale(placement.size(), placement.size(), placement.size());
		AABB bounds = state.getModelBoundingBox();
		poseStack.translate(0.0, 0.0, -bounds.maxZ);
		state.submit(poseStack, nodes, light, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}

	/** Where this grid's items lie on the block now at its position, or null when that block shows no grid. */
	private static @Nullable Placement[] placements(ClientLevel level, Entry entry) {
		BlockState state = level.getBlockState(entry.pos);
		if (state.is(Blocks.CRAFTING_TABLE)) return bind(entry, null, state, CRAFTING_TABLE);
		if (!(level.getBlockEntity(entry.pos) instanceof DynamicBlockEntity blockEntity)
				|| !blockEntity.assemblyOffset().equals(BlockPos.ZERO)) return null;
		DynamicContentDefinition definition = DynamicContentCatalog.find(blockEntity.contentId());
		if (definition == null) return null;
		if (entry.layoutDefinition == definition && entry.layoutState == state) return entry.placements;
		return bind(entry, definition, state, workstationPlacements(definition, state));
	}

	private static @Nullable Placement[] bind(Entry entry, @Nullable DynamicContentDefinition definition,
			BlockState state, @Nullable Placement[] placements) {
		if (entry.layoutState == state && entry.layoutDefinition == definition && entry.placements == placements) {
			return placements;
		}
		entry.layoutDefinition = definition;
		entry.layoutState = state;
		entry.placements = placements;
		if (placements != null) {
			for (int index = 0; index < entry.slots.length; index++) {
				entry.placementOf[index] = -1;
				for (int candidate = 0; candidate < placements.length; candidate++) {
					if (placements[candidate].slot() == entry.slots[index]) {
						entry.placementOf[index] = candidate;
						break;
					}
				}
			}
		}
		return placements;
	}

	/**
	 * A workstation's grid on the top of its model (all cells of a multi-cell block), turned with the block. Null for
	 * a workstation without a crafting grid, a model without a sensible top, or a block tilted onto a wall or ceiling.
	 */
	static @Nullable Placement[] workstationPlacements(DynamicContentDefinition definition, BlockState state) {
		GridDisplayLayout.Grid grid = GridDisplayLayout.workstationGrid(definition.workstation());
		if (grid == null || definition.block() == null || !state.hasProperty(DynamicCarrierBlock.FACING)) return null;
		Direction facing = DynamicCarrierBlock.modelFacing(definition, state);
		if (DynamicCarrierBlock.modelOrientation(definition, state) != DynamicBlockOrientation.yaw(facing)) return null;
		List<Box> boxes = new ArrayList<>();
		List<Box> obstacles = new ArrayList<>();
		DynamicBlockAssembly assembly = definition.block().assembly();
		DynamicBlockModel model = definition.blockModel();
		if (assembly != null) {
			int variant = state.getValue(DynamicCarrierBlock.ASSEMBLY_VARIANT);
			for (DynamicBlockAssemblyCell cell : assembly.variant(variant).cells()) {
				addElements(cell.elements(), cell.offsetX(), cell.offsetY(), cell.offsetZ(), boxes, obstacles);
			}
		} else {
			switch (definition.block().shape()) {
				case FULL_CUBE -> boxes.add(new Box(0, 0, 0, 1, 1, 1));
				case SLAB -> boxes.add(new Box(0, 0, 0, 1, 0.5, 1));
				case CUSTOM -> {
					if (model == null) return null;
					addElements(model.elements(), 0, 0, 0, boxes, obstacles);
				}
				default -> {
					return null;
				}
			}
		}
		GridDisplayLayout.Surface surface = GridDisplayLayout.surface(boxes, obstacles);
		if (surface == null) return null;
		return GridDisplayLayout.turn(GridDisplayLayout.place(grid, surface, Direction.NORTH), facing);
	}

	private static void addElements(List<DynamicBlockModelElement> elements, int offsetX, int offsetY, int offsetZ,
			List<Box> boxes, List<Box> obstacles) {
		for (DynamicBlockModelElement element : elements) {
			Box box = new Box(offsetX + element.fromX() / 16.0, offsetY + element.fromY() / 16.0,
					offsetZ + element.fromZ() / 16.0, offsetX + element.toX() / 16.0, offsetY + element.toY() / 16.0,
					offsetZ + element.toZ() / 16.0);
			// A turned element is no flat top, but it may stand over one.
			(element.rotation() == null ? boxes : obstacles).add(box);
		}
	}
}
