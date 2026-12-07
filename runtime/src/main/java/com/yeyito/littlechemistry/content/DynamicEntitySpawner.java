package com.yeyito.littlechemistry.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Shared validated spawn lifecycle used by spawner items and operator commands. */
public final class DynamicEntitySpawner {
	private static final double PLACEMENT_CLEARANCE = 1.0E-3;

	private DynamicEntitySpawner() {
	}

	public static @Nullable DynamicCarrierEntity spawn(ServerLevel level, DynamicContentDefinition definition,
			Vec3 position, float yRot, @Nullable LivingEntity source, EntitySpawnReason reason) {
		return spawn(level, definition, position, yRot, source, reason, null);
	}

	/**
	 * Spawns facing {@code yRot}. A {@code carried} item made by {@link DynamicCarrierEntity#toItem()} restores its
	 * saved state (and fuel) before the spawn callback runs.
	 */
	public static @Nullable DynamicCarrierEntity spawn(ServerLevel level, DynamicContentDefinition definition,
			Vec3 position, float yRot, @Nullable LivingEntity source, EntitySpawnReason reason,
			@Nullable ItemStack carried) {
		if (definition == null || definition.type() != DynamicContentType.ENTITY) return null;
		if (definition.entity().disposition() == DynamicEntityDisposition.HOSTILE
				&& level.getDifficulty() == Difficulty.PEACEFUL) return null;
		DynamicCarrierEntity entity = DynamicEntityObjects.carrier(
				definition.entity().movement(), definition.entity().disposition()).create(level, reason);
		if (entity == null) return null;
		entity.setDefinition(definition);
		entity.snapTo(position.x(), position.y(), position.z(), yRot, 0.0F);
		// Mobs draw their body and head yaw, not the entity yaw: without these it would face south until it turned.
		entity.yHeadRot = entity.getYRot();
		entity.yBodyRot = entity.getYRot();
		entity.yHeadRotO = entity.yHeadRot;
		entity.yBodyRotO = entity.yBodyRot;
		if (!level.getWorldBorder().isWithinBounds(entity.getBoundingBox()) || !level.noCollision(entity)) return null;
		entity.finalizeSpawn(level, level.getCurrentDifficultyAt(entity.blockPosition()), reason, null);
		if (carried != null) entity.restoreFrom(carried);
		if (!level.addFreshEntity(entity)) return null;
		entity.initializeBehavior();
		level.gameEvent(GameEvent.ENTITY_PLACE, position, GameEvent.Context.of(source == null ? entity : source));
		return entity;
	}

	/**
	 * Centers a generated entity in the clicked face's adjacent cell, then moves wide/tall carriers far enough outward
	 * that their own bounding box does not overlap the supporting block. This keeps side and underside placement usable
	 * for every bounded generated entity size instead of only one-block-wide carriers.
	 */
	public static Vec3 placementPosition(BlockPos clicked, Direction face, DynamicEntityProperties properties) {
		return placementPosition(clicked, face, properties.width(), properties.height());
	}

	static Vec3 placementPosition(BlockPos clicked, Direction face, float width, float height) {
		Vec3 base = Vec3.atBottomCenterOf(clicked.relative(face));
		if (face.getAxis().isHorizontal()) {
			double outward = Math.max(0.0, width * 0.5 - 0.5 + PLACEMENT_CLEARANCE);
			return base.add(face.getStepX() * outward, 0.0, face.getStepZ() * outward);
		}
		if (face == Direction.DOWN) {
			return base.add(0.0, -Math.max(0.0, height - 1.0 + PLACEMENT_CLEARANCE), 0.0);
		}
		return base;
	}
}
