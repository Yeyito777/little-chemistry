package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.worldgen.NaturalCubeBlock;
import com.yeyito.littlechemistry.worldgen.NaturalPlantBlock;
import com.yeyito.littlechemistry.worldgen.WorldgenBlocks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Realm portals: lighting a frame with the activation item, the destination of a portal block (the realm, or home
 * from inside it), the matching portal built on the realm side, and the record of every lit portal per realm
 * ({@code little-chemistry/realm-portals.json}) used to arrive at an existing portal and to remove every portal of a
 * deleted realm (loaded chunks at once, the rest when their chunks load).
 */
public final class RealmPortals {
	public static final int MAX_SIZE = 21;
	private static final int LINK_RADIUS = 48;

	/** One lit portal: its dimension, lowest interior corner, axis, and interior size. */
	record Lit(String realm, String dimension, BlockPos corner, Direction.Axis axis, int width, int height, String link) {
		Lit(String realm, String dimension, BlockPos corner, Direction.Axis axis, int width, int height) {
			this(realm, dimension, corner, axis, width, height, "");
		}

		boolean contains(String dimensionId, BlockPos position) {
			if (!dimension.equals(dimensionId)) return false;
			int along = axis == Direction.Axis.X ? position.getX() - corner.getX() : position.getZ() - corner.getZ();
			int across = axis == Direction.Axis.X ? position.getZ() - corner.getZ() : position.getX() - corner.getX();
			int up = position.getY() - corner.getY();
			return across == 0 && along >= 0 && along < width && up >= 0 && up < height;
		}

		List<BlockPos> cells() {
			List<BlockPos> cells = new ArrayList<>();
			for (int along = 0; along < width; along++) {
				for (int up = 0; up < height; up++) {
					cells.add(axis == Direction.Axis.X ? corner.offset(along, up, 0) : corner.offset(0, up, along));
				}
			}
			return cells;
		}
	}

	private static final List<Lit> LIT = new ArrayList<>();
	/** Portals of deleted realms still to remove, by dimension and chunk. */
	private static final Map<String, Set<Long>> PENDING_REMOVAL = new HashMap<>();
	private static final List<Lit> REMOVING = new ArrayList<>();
	private static @Nullable Path file;
	private static @Nullable MinecraftServer loadedFor;

	private RealmPortals() {
	}

	static void register() {
		UseBlockCallback.EVENT.register(RealmPortals::useOnBlock);
		ServerChunkEvents.CHUNK_LOAD.register(RealmPortals::chunkLoaded);
	}

	// ---- persistence

	private static synchronized void ensureLoaded(MinecraftServer running) {
		if (loadedFor == running) return;
		loadedFor = running;
		LIT.clear();
		REMOVING.clear();
		PENDING_REMOVAL.clear();
		file = running.getWorldPath(LevelResource.ROOT).resolve("little-chemistry").resolve("realm-portals.json");
		if (!Files.isRegularFile(file)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			for (String list : List.of("lit", "removing")) {
				if (!root.has(list)) continue;
				for (JsonElement element : root.getAsJsonArray(list)) {
					JsonObject value = element.getAsJsonObject();
					Lit lit = new Lit(value.get("realm").getAsString(), value.get("dimension").getAsString(),
							new BlockPos(value.get("x").getAsInt(), value.get("y").getAsInt(), value.get("z").getAsInt()),
							Direction.Axis.byName(value.get("axis").getAsString()), value.get("width").getAsInt(),
							value.get("height").getAsInt(), value.has("link") ? value.get("link").getAsString() : "");
					(list.equals("lit") ? LIT : REMOVING).add(lit);
				}
			}
			for (Lit lit : REMOVING) pend(lit);
		} catch (IOException | RuntimeException failure) {
			LittleChemistry.LOGGER.warn("Could not read realm portals", failure);
		}
	}

	private static void save() {
		if (file == null) return;
		JsonObject root = new JsonObject();
		for (String list : List.of("lit", "removing")) {
			JsonArray array = new JsonArray();
			for (Lit lit : list.equals("lit") ? LIT : REMOVING) {
				JsonObject value = new JsonObject();
				value.addProperty("realm", lit.realm());
				value.addProperty("dimension", lit.dimension());
				value.addProperty("x", lit.corner().getX());
				value.addProperty("y", lit.corner().getY());
				value.addProperty("z", lit.corner().getZ());
				value.addProperty("axis", lit.axis().getName());
				value.addProperty("width", lit.width());
				value.addProperty("height", lit.height());
				if (!lit.link().isEmpty()) value.addProperty("link", lit.link());
				array.add(value);
			}
			root.add(list, array);
		}
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
					java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			LittleChemistry.LOGGER.warn("Could not save realm portals", failure);
		}
	}

	// ---- lighting

	private static InteractionResult useOnBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.isEmpty() || player.isSpectator()) return InteractionResult.PASS;
		for (DynamicContentDefinition realm : DynamicDimensions.realms()) {
			DynamicRealmPortal portal = realm.dimension().portal();
			if (portal == null || !activates(stack, portal.activation(), realm)) continue;
			if (!isFrame(level, hit.getBlockPos(), portal.frame(), realm)) continue;
			// The clicked face's neighbour (like flint and steel), else any in-plane neighbour of the clicked frame
			// block, so clicking a frame's front face works too.
			BlockPos clicked = hit.getBlockPos();
			BlockPos start = clicked.relative(hit.getDirection());
			Lit shape = null;
			for (Direction.Axis axis : List.of(Direction.Axis.X, Direction.Axis.Z)) {
				Direction along = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
				for (BlockPos candidate : List.of(start, clicked.above(), clicked.below(), clicked.relative(along),
						clicked.relative(along.getOpposite()))) {
					shape = shape(level, candidate, axis, position -> isFrame(level, position, portal.frame(), realm));
					if (shape != null) break;
				}
				if (shape != null) break;
			}
			if (shape == null) continue;
			if (level instanceof ServerLevel server) {
				light(server, realm, shape);
				SoundEvent sound = RealmPortalBlock.sound(portal.sound());
				if (sound != null) level.playSound(null, start, sound, SoundSource.BLOCKS, 1F, 1F);
				if (!player.getAbilities().instabuild) {
					if (stack.isDamageableItem() && player instanceof ServerPlayer serverPlayer) {
						stack.hurtAndBreak(1, serverPlayer, hand.asEquipmentSlot());
					} else if (portal.consume()) {
						stack.shrink(1);
					}
				}
			}
			return InteractionResult.SUCCESS;
		}
		if (level instanceof ServerLevel server) {
			for (RealmLinks.Way way : RealmLinks.portalWays(server)) {
				DynamicRealmPortal portal = way.exit().portal();
				if (portal == null || !activates(stack, portal.activation(), null)) continue;
				if (!isFrame(level, hit.getBlockPos(), portal.frame(), null)) continue;
				Lit shape = frameShape(level, hit, position -> isFrame(level, position, portal.frame(), null));
				if (shape == null) continue;
				lightLink(server, way.link(), way.key(), shape);
				SoundEvent sound = RealmPortalBlock.sound(portal.sound());
				if (sound != null) level.playSound(null, shape.corner(), sound, SoundSource.BLOCKS, 1F, 1F);
				if (!player.getAbilities().instabuild) {
					if (stack.isDamageableItem() && player instanceof ServerPlayer serverPlayer) {
						stack.hurtAndBreak(1, serverPlayer, hand.asEquipmentSlot());
					} else if (portal.consume()) {
						stack.shrink(1);
					}
				}
				return InteractionResult.SUCCESS;
			}
		}
		return InteractionResult.PASS;
	}

	/** The lit area of a frame around the clicked block (like flint and steel, or any in-plane neighbour). */
	private static @Nullable Lit frameShape(Level level, BlockHitResult hit, java.util.function.Predicate<BlockPos> frame) {
		BlockPos clicked = hit.getBlockPos();
		BlockPos start = clicked.relative(hit.getDirection());
		for (Direction.Axis axis : List.of(Direction.Axis.X, Direction.Axis.Z)) {
			Direction along = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
			for (BlockPos candidate : List.of(start, clicked.above(), clicked.below(), clicked.relative(along),
					clicked.relative(along.getOpposite()))) {
				Lit shape = shape(level, candidate, axis, frame);
				if (shape != null) return shape;
			}
		}
		return null;
	}

	/** The carrier slot whose portal colour a link portal shows: a realm at either end, else 0. */
	static int tintSlot(RealmLink link) {
		for (String level : List.of(link.to(), link.from())) {
			DynamicContentDefinition realm = realmByLevel(level);
			if (realm != null) return realm.dimension().slot();
		}
		return 0;
	}

	private static @Nullable DynamicContentDefinition realmByLevel(String level) {
		for (DynamicContentDefinition realm : DynamicDimensions.realms()) {
			if (RealmDefinitions.levelKey(realm.name()).identifier().toString().equals(level)) return realm;
		}
		return null;
	}

	static void lightLink(ServerLevel level, RealmLink link, String key, Lit shape) {
		ensureLoaded(level.getServer());
		DynamicContentDefinition realm = realmByLevel(link.to());
		Lit lit = new Lit(realm == null ? "" : realm.name(), level.dimension().identifier().toString(), shape.corner(),
				shape.axis(), shape.width(), shape.height(), key);
		BlockState portal = RealmPortalBlock.state(tintSlot(link), shape.axis());
		for (BlockPos cell : lit.cells()) level.setBlock(cell, portal, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		synchronized (RealmPortals.class) {
			LIT.removeIf(existing -> existing.dimension().equals(lit.dimension()) && existing.corner().equals(lit.corner()));
			LIT.add(lit);
			save();
		}
		DynamicDimensions.STATS.portalsLit++;
	}

	/** The lit portal containing {@code position}, or null. */
	static synchronized @Nullable Lit litAt(ServerLevel level, BlockPos position) {
		ensureLoaded(level.getServer());
		String dimension = level.dimension().identifier().toString();
		for (Lit lit : LIT) if (lit.contains(dimension, position)) return lit;
		return null;
	}

	/** Arrival beside the link's return portal near the transition's spot (built there once if there is none). */
	static TeleportTransition withReturnPortal(TeleportTransition transition, RealmLink link) {
		ServerLevel level = transition.newLevel();
		String key = link.id() + "#back";
		String dimension = level.dimension().identifier().toString();
		BlockPos from = BlockPos.containing(transition.position());
		Lit best = null;
		double bestDistance = Double.MAX_VALUE;
		synchronized (RealmPortals.class) {
			ensureLoaded(level.getServer());
			for (Lit lit : LIT) {
				if (!lit.link().equals(key) || !lit.dimension().equals(dimension)) continue;
				double distance = lit.corner().distToCenterSqr(from.getX(), lit.corner().getY(), from.getZ());
				if (distance < LINK_RADIUS * LINK_RADIUS && distance < bestDistance) {
					best = lit;
					bestDistance = distance;
				}
			}
		}
		Vec3 feet;
		if (best != null && level.getBlockState(best.corner()).getBlock() instanceof RealmPortalBlock) {
			feet = beside(level, best.corner(), best.axis());
		} else {
			BlockPos spot = from;
			WorldgenBlocks.Source frame;
			try {
				frame = RealmBuilder.placeable(link.exit().portal().frame(), null, DynamicDimensions.catalogByName(), "portal frame");
			} catch (RuntimeException unresolved) {
				frame = new WorldgenBlocks.Vanilla(Blocks.OBSIDIAN.defaultBlockState());
			}
			Lit shape = buildFrame(level, frame, spot);
			lightLink(level, link, key, shape);
			DynamicDimensions.STATS.portalsBuilt++;
			feet = Vec3.atBottomCenterOf(spot);
		}
		return new TeleportTransition(level, feet, transition.deltaMovement(), transition.yRot(), transition.xRot(),
				transition.missingRespawnBlock(), transition.asPassenger(), transition.relatives(), transition.postTeleportTransition());
	}

	/** Builds an empty 2x3 frame just north of {@code feet} and returns its interior. */
	private static Lit buildFrame(ServerLevel level, WorldgenBlocks.Source frame, BlockPos feet) {
		int z = feet.getZ() - 1;
		for (int x = feet.getX() - 1; x <= feet.getX() + 2; x++) {
			for (int y = feet.getY() - 1; y <= feet.getY() + 3; y++) {
				BlockPos cell = new BlockPos(x, y, z);
				boolean edge = x == feet.getX() - 1 || x == feet.getX() + 2 || y == feet.getY() - 1 || y == feet.getY() + 3;
				if (edge) frame.place(level, cell, level.getBlockState(cell), -1, Rotation.NONE);
				else level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		return new Lit("", "", new BlockPos(feet.getX(), feet.getY(), z), Direction.Axis.X, 2, 3);
	}

	static boolean activates(ItemStack stack, String activation, @Nullable DynamicContentDefinition owner) {
		Identifier content = stack.get(DynamicContentObjects.CONTENT_ID);
		if (activation.equals("self") || activation.startsWith("content:")) {
			if (owner == null && activation.equals("self")) return false;
			String name = activation.equals("self") ? owner.name() : activation.substring("content:".length());
			return content != null && content.equals(LittleChemistry.id(name));
		}
		if (content != null) return false;
		Identifier id = Identifier.tryParse(activation);
		return id != null && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
	}

	/** Whether the block at {@code position} is the portal's frame block. */
	static boolean isFrame(BlockGetter level, BlockPos position, String frame, @Nullable DynamicContentDefinition owner) {
		BlockState state = level.getBlockState(position);
		if (frame.equals("self") || frame.startsWith("content:")) {
			if (owner == null && frame.equals("self")) return false;
			String name = frame.equals("self") ? owner.name() : frame.substring("content:".length());
			if (state.getBlock() instanceof NaturalCubeBlock cube) {
				return cube.definition() != null && cube.definition().name().equals(name);
			}
			if (state.getBlock() instanceof NaturalPlantBlock plant) {
				return plant.definition() != null && plant.definition().name().equals(name);
			}
			return level.getBlockEntity(position) instanceof DynamicBlockEntity entity && entity.contentId() != null
					&& entity.contentId().equals(LittleChemistry.id(name));
		}
		Identifier id = Identifier.tryParse(frame);
		return id != null && BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(id);
	}

	private static boolean open(BlockState state) {
		return (state.isAir() || state.canBeReplaced()) && state.getFluidState().isEmpty()
				&& !(state.getBlock() instanceof RealmPortalBlock);
	}

	/**
	 * The empty rectangle enclosed by frame blocks in the vertical plane along {@code axis} containing {@code start}, or
	 * null when the area is not a closed rectangle 1x2..21x21 with frame on every side (corners optional).
	 */
	static @Nullable Lit shape(BlockGetter level, BlockPos start, Direction.Axis axis,
			java.util.function.Predicate<BlockPos> frame) {
		if (!open(level.getBlockState(start))) return null;
		Direction along = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		Set<BlockPos> seen = new HashSet<>();
		Deque<BlockPos> queue = new ArrayDeque<>();
		queue.add(start);
		seen.add(start);
		int minAlong = Integer.MAX_VALUE;
		int maxAlong = Integer.MIN_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		Direction[] directions = {along, along.getOpposite(), Direction.UP, Direction.DOWN};
		while (!queue.isEmpty()) {
			BlockPos cell = queue.poll();
			int coordinate = axis == Direction.Axis.X ? cell.getX() : cell.getZ();
			minAlong = Math.min(minAlong, coordinate);
			maxAlong = Math.max(maxAlong, coordinate);
			minY = Math.min(minY, cell.getY());
			maxY = Math.max(maxY, cell.getY());
			if (maxAlong - minAlong >= MAX_SIZE || maxY - minY >= MAX_SIZE || seen.size() > MAX_SIZE * MAX_SIZE) return null;
			for (Direction direction : directions) {
				BlockPos next = cell.relative(direction);
				if (seen.contains(next)) continue;
				BlockState state = level.getBlockState(next);
				if (open(state)) {
					seen.add(next);
					queue.add(next);
				} else if (!frame.test(next)) {
					return null;
				}
			}
		}
		int width = maxAlong - minAlong + 1;
		int height = maxY - minY + 1;
		if (seen.size() != width * height || height < 2) return null;
		BlockPos corner = axis == Direction.Axis.X ? new BlockPos(minAlong, minY, start.getZ())
				: new BlockPos(start.getX(), minY, minAlong);
		return new Lit("", "", corner, axis, width, height);
	}

	static void light(ServerLevel level, DynamicContentDefinition realm, Lit shape) {
		ensureLoaded(level.getServer());
		Lit lit = new Lit(realm.name(), level.dimension().identifier().toString(), shape.corner(), shape.axis(),
				shape.width(), shape.height());
		BlockState portal = RealmPortalBlock.state(realm.dimension().slot(), shape.axis());
		for (BlockPos cell : lit.cells()) level.setBlock(cell, portal, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		synchronized (RealmPortals.class) {
			LIT.removeIf(existing -> existing.dimension().equals(lit.dimension()) && existing.corner().equals(lit.corner()));
			LIT.add(lit);
			save();
		}
		DynamicDimensions.STATS.portalsLit++;
	}

	// ---- travel

	/** Where a realm portal block at {@code position} sends {@code entity}. */
	static @Nullable TeleportTransition destination(ServerLevel current, Entity entity, BlockPos position, int slot,
			Direction.Axis axis) {
		Lit at = litAt(current, position);
		if (at != null && !at.link().isEmpty()) return RealmLinks.portalDestination(current, entity, at.link(), position, axis);
		DynamicContentDefinition realm = DynamicDimensions.bySlot(slot);
		ServerLevel target = realm == null ? null : DynamicDimensions.level(current.getServer(), realm.name());
		if (realm == null || target == null) return null;
		DynamicRealmPortal portal = realm.dimension().portal();
		if (current == target) return RealmReturns.homeTransition(entity, current);
		ensureLoaded(current.getServer());
		RealmReturns.remember(entity, current, realm.name(), beside(current, position, axis));
		Vec3 arrival = linkedArrival(target, realm, position);
		return new TeleportTransition(target, arrival, Vec3.ZERO, entity.getYRot(), entity.getXRot(), arrivalSound(portal));
	}

	/** A standing spot just outside the portal's plane at {@code position} (for coming back out of it). */
	static Vec3 beside(ServerLevel level, BlockPos position, Direction.Axis axis) {
		BlockPos bottom = position;
		while (level.getBlockState(bottom.below()).getBlock() instanceof RealmPortalBlock) bottom = bottom.below();
		Direction outward = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
		for (int down = 0; down <= 2; down++) {
			for (Direction side : List.of(outward, outward.getOpposite())) {
				BlockPos feet = bottom.relative(side).below(down);
				if (RealmArrival.fits(level, feet)) return Vec3.atBottomCenterOf(feet);
			}
		}
		return Vec3.atBottomCenterOf(bottom.relative(outward));
	}

	/** Arrival beside the realm-side portal nearest {@code from}'s column, built (and recorded) if there is none. */
	static Vec3 linkedArrival(ServerLevel realmLevel, DynamicContentDefinition realm, BlockPos from) {
		String dimension = realmLevel.dimension().identifier().toString();
		Lit best = null;
		double bestDistance = Double.MAX_VALUE;
		synchronized (RealmPortals.class) {
			for (Lit lit : LIT) {
				if (!lit.realm().equals(realm.name()) || !lit.dimension().equals(dimension)) continue;
				double distance = lit.corner().distToCenterSqr(from.getX(), lit.corner().getY(), from.getZ());
				if (distance < LINK_RADIUS * LINK_RADIUS && distance < bestDistance) {
					best = lit;
					bestDistance = distance;
				}
			}
		}
		if (best != null) {
			realmLevel.getChunk(best.corner().getX() >> 4, best.corner().getZ() >> 4);
			if (realmLevel.getBlockState(best.corner()).getBlock() instanceof RealmPortalBlock) {
				return beside(realmLevel, best.corner(), best.axis());
			}
			synchronized (RealmPortals.class) {
				LIT.remove(best);
				save();
			}
		}
		Vec3 feet = RealmArrival.find(realmLevel, realm, from);
		return buildReturnPortal(realmLevel, realm, BlockPos.containing(feet));
	}

	/** Builds a lit 2x3 portal in a frame just north of {@code feet} and returns the arrival spot in front of it. */
	static Vec3 buildReturnPortal(ServerLevel level, DynamicContentDefinition realm, BlockPos feet) {
		DynamicRealmPortal portal = realm.dimension().portal();
		WorldgenBlocks.Source frame;
		try {
			frame = RealmBuilder.placeable(portal == null ? realm.dimension().platform() : portal.frame(), realm,
					DynamicDimensions.catalogByName(), "portal frame");
		} catch (RuntimeException unresolved) {
			frame = new WorldgenBlocks.Vanilla(Blocks.OBSIDIAN.defaultBlockState());
		}
		int z = feet.getZ() - 1;
		for (int x = feet.getX() - 1; x <= feet.getX() + 2; x++) {
			for (int y = feet.getY() - 1; y <= feet.getY() + 3; y++) {
				BlockPos cell = new BlockPos(x, y, z);
				boolean edge = x == feet.getX() - 1 || x == feet.getX() + 2 || y == feet.getY() - 1 || y == feet.getY() + 3;
				if (edge) frame.place(level, cell, level.getBlockState(cell), -1, Rotation.NONE);
				else level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		Lit lit = new Lit(realm.name(), level.dimension().identifier().toString(), new BlockPos(feet.getX(), feet.getY(), z),
				Direction.Axis.X, 2, 3);
		light(level, realm, lit);
		DynamicDimensions.STATS.portalsBuilt++;
		return Vec3.atBottomCenterOf(feet);
	}

	static TeleportTransition.PostTeleportTransition arrivalSound(@Nullable DynamicRealmPortal portal) {
		SoundEvent sound = portal == null ? null : RealmPortalBlock.sound(portal.sound());
		return entity -> {
			if (sound != null) entity.level().playSound(null, entity.blockPosition(), sound, SoundSource.PLAYERS, 0.8F, 1F);
			if (entity instanceof ServerPlayer player) DynamicDimensions.applyGravity(player, player.level());
		};
	}

	// ---- deletion

	/** Removes every portal of realms no longer in the catalog (loaded chunks now, others as they load). */
	static void catalogChanged(MinecraftServer running, Set<String> realms) {
		ensureLoaded(running);
		List<Lit> gone = new ArrayList<>();
		synchronized (RealmPortals.class) {
			Set<String> links = new HashSet<>();
			for (RealmLink link : RealmLinks.all(running)) links.add(link.id());
			for (Lit lit : LIT) {
				if (lit.link().isEmpty() ? !realms.contains(lit.realm())
						: !links.contains(lit.link().replace("#back", ""))) gone.add(lit);
			}
			if (gone.isEmpty()) return;
			LIT.removeAll(gone);
			REMOVING.addAll(gone);
			for (Lit lit : gone) pend(lit);
			save();
		}
		for (Lit lit : gone) if (lit.link().isEmpty()) RealmReturns.forgetRealm(lit.realm());
		LittleChemistry.LOGGER.info("Removing {} portals of deleted realms", gone.size());
	}

	private static void pend(Lit lit) {
		for (BlockPos cell : lit.cells()) {
			PENDING_REMOVAL.computeIfAbsent(lit.dimension(), key -> new HashSet<>()).add(ChunkPos.containing(cell).pack());
		}
	}

	/** Removes pending portals in loaded chunks a little at a time. */
	static void tick(MinecraftServer running) {
		if (REMOVING.isEmpty() || running.getTickCount() % 20 != 0) return;
		ensureLoaded(running);
		boolean changed = false;
		synchronized (RealmPortals.class) {
			for (Lit lit : List.copyOf(REMOVING)) {
				ServerLevel level = running.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(lit.dimension())));
				if (level == null) {
					REMOVING.remove(lit);
					changed = true;
					continue;
				}
				boolean loaded = true;
				for (BlockPos cell : lit.cells()) loaded &= level.getChunkSource().getChunkNow(cell.getX() >> 4, cell.getZ() >> 4) != null;
				if (!loaded) continue;
				clear(level, lit);
				REMOVING.remove(lit);
				changed = true;
			}
			if (changed) save();
		}
	}

	private static void clear(ServerLevel level, Lit lit) {
		for (BlockPos cell : lit.cells()) {
			if (level.getBlockState(cell).getBlock() instanceof RealmPortalBlock) {
				level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	private static void chunkLoaded(ServerLevel level, LevelChunk chunk, boolean generated) {
		Set<Long> pending = PENDING_REMOVAL.get(level.dimension().identifier().toString());
		if (pending == null || !pending.contains(chunk.getPos().pack())) return;
		pending.remove(chunk.getPos().pack());
		// The tick removes it once all its chunks are loaded.
	}

	/** Lit portals (for commands and tests). */
	static synchronized List<Lit> lit(MinecraftServer running) {
		ensureLoaded(running);
		return List.copyOf(LIT);
	}
}
