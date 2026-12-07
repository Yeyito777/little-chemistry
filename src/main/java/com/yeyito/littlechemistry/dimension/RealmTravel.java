package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * Moving entities between levels by a {@link DynamicRealmArrival}: resolves the spot (generator arrival points, safe
 * ground, fixed, relative, random, the way back, spawn), remembers the way back, and runs arrival effects (sound,
 * gravity and rule attributes, {@link RealmTravelEvents#ARRIVED}). Server thread, outside the level tick loop or from
 * a callback the game runs between entity ticks (portals, behaviors).
 */
public final class RealmTravel {
	private RealmTravel() {
	}

	/** Sends {@code entity} to {@code to} by {@code arrival}; returns the moved entity, or null. */
	public static @Nullable Entity travel(Entity entity, ServerLevel to, DynamicRealmArrival arrival) {
		if (!(entity.level() instanceof ServerLevel from)) return null;
		TeleportTransition transition = transition(entity, from, to, arrival, null);
		return transition == null ? null : entity.teleport(transition);
	}

	/**
	 * The transition for {@code entity} leaving {@code from} for {@code to} by {@code arrival}, or null when there is no
	 * such level. {@code near} overrides the arrival's own column (portals arrive near where they were entered).
	 */
	static @Nullable TeleportTransition transition(Entity entity, ServerLevel from, ServerLevel to, DynamicRealmArrival arrival,
			@Nullable BlockPos near) {
		long started = System.nanoTime();
		ServerLevel target = to;
		Vec3 position;
		float yaw = Float.isNaN(arrival.yaw()) ? entity.getYRot() : arrival.yaw();
		DynamicContentDefinition realm = DynamicDimensions.realmOf(to);
		switch (arrival.kind()) {
			case RETURN -> {
				TeleportTransition home = RealmReturns.homeTransition(entity, from);
				return withEffects(home, from.dimension(), arrival, home.yRot());
			}
			case SPAWN -> {
				if (entity instanceof ServerPlayer player) {
					return withEffects(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING), from.dimension(),
							arrival, yaw);
				}
				BlockPos spawn = to.getRespawnData().pos();
				position = Vec3.atBottomCenterOf(to.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn));
			}
			case FIXED -> position = new Vec3(arrival.x(), arrival.y(), arrival.z());
			case RELATIVE -> {
				Vec3 at = entity.position().scale(arrival.scale()).add(arrival.x(), arrival.y(), arrival.z());
				position = safe(to, realm, BlockPos.containing(at), arrival.radius());
			}
			case RANDOM -> {
				double angle = entity.getRandom().nextDouble() * Math.PI * 2;
				double distance = Math.sqrt(entity.getRandom().nextDouble()) * arrival.radius();
				BlockPos column = BlockPos.containing(arrival.x() + Math.cos(angle) * distance, 0, arrival.z() + Math.sin(angle) * distance);
				position = safe(to, realm, column, 8);
			}
			case POINT -> {
				BlockPos column = near != null ? near : BlockPos.containing(arrival.x(), 0, arrival.z());
				RealmArrivalPoints points = RealmArrival.pointsFor(to);
				BlockPos point = points == null ? null : points.arrivalNear(to, column, arrival.tag());
				position = point != null ? Vec3.atBottomCenterOf(point) : safe(to, realm, column, arrival.radius());
			}
			default -> {
				BlockPos column = near != null ? near : BlockPos.containing(arrival.x(), 0, arrival.z());
				position = safe(to, realm, column, arrival.radius());
			}
		}
		position = clampToWorld(target, position);
		if (from != target && arrival.kind() != DynamicRealmArrival.Kind.RETURN
				&& (entity instanceof ServerPlayer || realm != null)) {
			RealmReturns.remember(entity, from, RealmReturns.levelName(target.dimension()));
		}
		DynamicDimensions.STATS.travelNanos += System.nanoTime() - started;
		DynamicDimensions.STATS.travels++;
		TeleportTransition transition = new TeleportTransition(target, position, Vec3.ZERO, yaw, entity.getXRot(),
				Set.of(), TeleportTransition.DO_NOTHING);
		return withEffects(transition, from.dimension(), arrival, yaw);
	}

	private static Vec3 safe(ServerLevel level, @Nullable DynamicContentDefinition realm, BlockPos column, int radius) {
		return RealmArrival.find(level, realm, column, radius <= 0 ? 24 : Math.min(radius, 256));
	}

	private static Vec3 clampToWorld(ServerLevel level, Vec3 position) {
		double border = level.getWorldBorder().getSize() / 2 - 1;
		double x = Mth.clamp(position.x, -border, border);
		double z = Mth.clamp(position.z, -border, border);
		return new Vec3(x, position.y, z);
	}

	/** Adds the arrival's effects (sound, attributes, the ARRIVED event) after whatever the transition already does. */
	static TeleportTransition withEffects(TeleportTransition base, ResourceKey<Level> from, DynamicRealmArrival arrival, float yaw) {
		SoundEvent sound = RealmPortalBlock.sound(arrival.sound());
		TeleportTransition.PostTeleportTransition previous = base.postTeleportTransition();
		TeleportTransition.PostTeleportTransition after = entity -> {
			previous.onTransition(entity);
			arrived(entity, from, arrival.effect(), sound);
		};
		return new TeleportTransition(base.newLevel(), base.position(), base.deltaMovement(), yaw, base.xRot(),
				base.missingRespawnBlock(), base.asPassenger(), base.relatives(), after);
	}

	/** Arrival effects for any realm travel (also used by realm portals). */
	static void arrived(Entity entity, ResourceKey<Level> from, @Nullable String effect, @Nullable SoundEvent sound) {
		if (sound != null) entity.level().playSound(null, entity.blockPosition(), sound, SoundSource.PLAYERS, 0.8F, 1F);
		if (entity instanceof LivingEntity living) {
			DynamicDimensions.applyGravity(living, living.level());
			RealmRulesEngine.applyAttributes(living, living.level());
		}
		if (entity instanceof ServerPlayer player) {
			RealmLinks.arrived(player);
			try {
				RealmTravelEvents.ARRIVED.invoker().arrived(player, from, player.level().dimension(), effect);
			} catch (RuntimeException failure) {
				RealmFiles.LOGGER.warn("A realm arrival listener failed", failure);
			}
		}
	}
}
