package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEntityDisposition;
import com.yeyito.littlechemistry.content.DynamicEntitySpawner;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Natural spawning of generated entities around players, a small vanilla-like spawner over the live spawn rules: once
 * a second each player gets one attempt at a random spot 24-64 blocks away, weighted among matching rules (plus an
 * empty weight so rare rules stay rare), within per-player caps. Naturally spawned carriers are tagged and despawn
 * when every player is far away, so they never pile up. Cost: one pass over the level's entities a second.
 */
public final class NaturalSpawning {
	public static final String TAG = "little_chemistry.natural";
	private static final int PERIOD = 20;
	/** Weight of "nothing" in each attempt's draw. */
	private static final int EMPTY_WEIGHT = 60;
	private static final int HOSTILE_CAP_PER_PLAYER = 16;
	private static final int OTHER_CAP_PER_PLAYER = 8;
	private static final double DESPAWN_FAR = 128;
	private static final double DESPAWN_IDLE = 40;

	private NaturalSpawning() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NaturalSpawning::tick);
	}

	private record Natural(DynamicCarrierEntity entity, @Nullable DynamicContentDefinition definition) {
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % PERIOD != 0) return;
		WorldgenIndex index = NaturalWorldgen.index();
		for (ServerLevel level : server.getAllLevels()) {
			List<Natural> naturals = despawnAndCollect(level);
			if (index.spawns().isEmpty() || !level.getGameRules().get(GameRules.SPAWN_MOBS)) continue;
			String dimension = level.dimension().identifier().toString();
			List<WorldgenIndex.Spawn> rules = new ArrayList<>();
			for (WorldgenIndex.Spawn rule : index.spawns()) if (rule.where().dimension(dimension)) rules.add(rule);
			if (rules.isEmpty()) continue;
			List<ServerPlayer> players = new ArrayList<>();
			for (ServerPlayer player : level.players()) if (!player.isSpectator()) players.add(player);
			if (players.isEmpty()) continue;
			int hostile = 0;
			for (Natural natural : naturals) if (hostile(natural.definition())) hostile++;
			int other = naturals.size() - hostile;
			for (ServerPlayer player : players) {
				attempt(level, player, rules, naturals, hostile < HOSTILE_CAP_PER_PLAYER * players.size(),
						other < OTHER_CAP_PER_PLAYER * players.size());
			}
		}
	}

	private static boolean hostile(@Nullable DynamicContentDefinition definition) {
		return definition != null && definition.entity() != null
				&& definition.entity().disposition() == DynamicEntityDisposition.HOSTILE;
	}

	private static List<Natural> despawnAndCollect(ServerLevel level) {
		List<Natural> naturals = new ArrayList<>();
		RandomSource random = level.getRandom();
		for (Entity entity : level.getAllEntities()) {
			if (!(entity instanceof DynamicCarrierEntity carrier) || !carrier.entityTags().contains(TAG) || !carrier.isAlive()) continue;
			if (carrier.isPassenger() || carrier.isVehicle() || carrier.hasCustomName()) {
				naturals.add(new Natural(carrier, carrier.definition()));
				continue;
			}
			Player nearest = level.getNearestPlayer(carrier, -1.0);
			if (nearest != null) {
				double distance = nearest.distanceTo(carrier);
				if (distance > DESPAWN_FAR || distance > DESPAWN_IDLE && random.nextInt(40) == 0) {
					carrier.discard();
					continue;
				}
			}
			naturals.add(new Natural(carrier, carrier.definition()));
		}
		return naturals;
	}

	private static void attempt(ServerLevel level, ServerPlayer player, List<WorldgenIndex.Spawn> rules,
			List<Natural> naturals, boolean hostileRoom, boolean otherRoom) {
		RandomSource random = level.getRandom();
		int total = EMPTY_WEIGHT;
		for (WorldgenIndex.Spawn rule : rules) total += rule.rule().weight();
		int draw = random.nextInt(total);
		WorldgenIndex.Spawn chosen = null;
		for (WorldgenIndex.Spawn rule : rules) {
			draw -= rule.rule().weight();
			if (draw < 0) {
				chosen = rule;
				break;
			}
		}
		if (chosen == null) return;
		if (hostile(chosen.definition()) ? !hostileRoom : !otherRoom) return;
		double angle = random.nextDouble() * Math.PI * 2;
		double distance = 24 + random.nextDouble() * 40;
		int x = (int) Math.floor(player.getX() + Math.cos(angle) * distance);
		int z = (int) Math.floor(player.getZ() + Math.sin(angle) * distance);
		BlockPos spot = spot(level, chosen.rule(), x, z, random);
		if (spot == null || !fits(level, chosen, spot)) return;
		int nearby = 0;
		for (Natural natural : naturals) {
			if (natural.definition() != null && natural.definition().name().equals(chosen.definition().name())
					&& natural.entity().distanceToSqr(Vec3.atCenterOf(spot)) < 64 * 64) nearby++;
		}
		int room = chosen.rule().maxNearby() - nearby;
		if (room <= 0) return;
		DynamicMobSpawn rule = chosen.rule();
		int group = Math.min(room, rule.minGroup() + random.nextInt(rule.maxGroup() - rule.minGroup() + 1));
		int spawned = 0;
		for (int member = 0; member < group * 3 && spawned < group; member++) {
			BlockPos position = member == 0 ? spot
					: spot(level, rule, spot.getX() + random.nextInt(9) - 4, spot.getZ() + random.nextInt(9) - 4, random);
			if (position == null || !fits(level, chosen, position)) continue;
			DynamicCarrierEntity entity = DynamicEntitySpawner.spawn(level, chosen.definition(), Vec3.atBottomCenterOf(position),
					random.nextFloat() * 360F, null, EntitySpawnReason.NATURAL);
			if (entity == null) continue;
			entity.addTag(TAG);
			naturals.add(new Natural(entity, chosen.definition()));
			spawned++;
		}
		if (spawned > 0) NaturalWorldgen.STATS.count("spawn", chosen.definition().name(), spawned);
	}

	/** Light, time, height, biome, and player-distance rules at a candidate spot. */
	private static boolean fits(ServerLevel level, WorldgenIndex.Spawn spawn, BlockPos position) {
		DynamicMobSpawn rule = spawn.rule();
		if (position.getY() < rule.minY() || position.getY() > rule.maxY()) return false;
		if (!level.isPositionEntityTicking(position) || !level.getWorldBorder().isWithinBounds(position)) return false;
		if (level.getNearestPlayer(position.getX() + 0.5, position.getY(), position.getZ() + 0.5, 24, false) != null) return false;
		int light = level.getMaxLocalRawBrightness(position);
		if (light < rule.minLight() || light > rule.maxLight()) return false;
		boolean day = level.isBrightOutside();
		if (rule.time() == DynamicSpawnTime.DAY && !day || rule.time() == DynamicSpawnTime.NIGHT && day) return false;
		return spawn.where().biome(level.getBiome(position));
	}

	/** A position of the rule's kind in column (x, z), or null. */
	private static @Nullable BlockPos spot(ServerLevel level, DynamicMobSpawn rule, int x, int z, RandomSource random) {
		if (!level.hasChunk(x >> 4, z >> 4)) return null;
		int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		switch (rule.placement()) {
			case SURFACE -> {
				BlockPos position = new BlockPos(x, surface, z);
				return standable(level, position) && level.canSeeSky(position) ? position : null;
			}
			case CAVE -> {
				int top = Math.min(rule.maxY(), surface - 8);
				int bottom = Math.max(rule.minY(), level.getMinY() + 1);
				if (top <= bottom) return null;
				BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos(x, bottom + random.nextInt(top - bottom + 1), z);
				for (int step = 0; step < 16 && position.getY() > level.getMinY(); step++, position.move(Direction.DOWN)) {
					if (standable(level, position) && !level.canSeeSky(position)) return position.immutable();
				}
				return null;
			}
			case WATER -> {
				int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
				int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
				if (top - floor < 1) return null;
				BlockPos position = new BlockPos(x, floor + random.nextInt(top - floor), z);
				return level.getFluidState(position).is(Fluids.WATER) && level.getFluidState(position.above()).is(Fluids.WATER)
						? position : null;
			}
			case AIR -> {
				BlockPos position = new BlockPos(x, surface + 2 + random.nextInt(10), z);
				return level.getBlockState(position).isAir() && level.getBlockState(position.above()).isAir() ? position : null;
			}
		}
		return null;
	}

	private static boolean standable(ServerLevel level, BlockPos position) {
		BlockState feet = level.getBlockState(position);
		BlockState head = level.getBlockState(position.above());
		BlockPos below = position.below();
		return feet.getCollisionShape(level, position).isEmpty() && feet.getFluidState().isEmpty()
				&& head.getCollisionShape(level, position.above()).isEmpty() && head.getFluidState().isEmpty()
				&& level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
	}
}
