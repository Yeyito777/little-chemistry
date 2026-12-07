package com.yeyito.littlechemistry.renderfx;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One end of a beam: a fixed point, a block's centre, or an entity it follows (at an {@link Anchor}), each plus an
 * offset in blocks. Endpoints that follow an entity move with it on every client, smoothly between ticks.
 */
public record BeamEndpoint(Type type, double x, double y, double z, int entity, Anchor anchor) {
	public enum Type { POINT, BLOCK, ENTITY }

	/** Where on an entity an endpoint or trail attaches. */
	public enum Anchor {
		/** Middle of the bounding box. */
		CENTER,
		/** Eye height. */
		EYES,
		/** The feet. */
		FEET,
		/** Roughly where its main hand holds an item. */
		HAND,
		/** The top of its head. */
		HEAD
	}

	public BeamEndpoint {
		if (type == null || anchor == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			throw new IllegalArgumentException("Beam endpoint is invalid");
		}
	}

	public static BeamEndpoint at(Vec3 point) {
		return new BeamEndpoint(Type.POINT, point.x, point.y, point.z, -1, Anchor.CENTER);
	}

	public static BeamEndpoint at(double x, double y, double z) {
		return new BeamEndpoint(Type.POINT, x, y, z, -1, Anchor.CENTER);
	}

	/** The centre of a block (add {@link #offset} for its top: {@code at(pos).offset(0, 0.5, 0)}). */
	public static BeamEndpoint at(BlockPos block) {
		return new BeamEndpoint(Type.BLOCK, block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5, -1, Anchor.CENTER);
	}

	/** Follows the entity's centre. */
	public static BeamEndpoint at(Entity entity) {
		return at(entity, Anchor.CENTER);
	}

	public static BeamEndpoint at(Entity entity, Anchor anchor) {
		return new BeamEndpoint(Type.ENTITY, 0, 0, 0, entity.getId(), anchor);
	}

	/** Moves this endpoint by blocks (relative to the entity anchor or block centre). */
	public BeamEndpoint offset(double dx, double dy, double dz) {
		return new BeamEndpoint(type, x + dx, y + dy, z + dz, entity, anchor);
	}

	/** Where this endpoint is now, or null when its entity is gone. */
	public @Nullable Vec3 resolve(Level level, float partialTick) {
		if (type != Type.ENTITY) return new Vec3(x, y, z);
		Entity target = level.getEntity(entity);
		if (target == null || target.isRemoved()) return null;
		return anchor(target, anchor, partialTick).add(x, y, z);
	}

	/** Anchor point on an entity, interpolated between ticks. */
	public static Vec3 anchor(Entity entity, Anchor anchor, float partialTick) {
		Vec3 feet = entity.getPosition(partialTick);
		return switch (anchor) {
			case FEET -> feet;
			case CENTER -> feet.add(0, entity.getBbHeight() * 0.5, 0);
			case EYES -> feet.add(0, entity.getEyeHeight(), 0);
			case HEAD -> feet.add(0, entity.getBbHeight(), 0);
			case HAND -> {
				float yaw = (float) Math.toRadians(entity instanceof net.minecraft.world.entity.LivingEntity living
						? living.yBodyRotO + (living.yBodyRot - living.yBodyRotO) * partialTick : entity.getYRot(partialTick));
				double side = entity.getBbWidth() * 0.6;
				double forward = entity.getBbWidth() * 0.45;
				double rightX = -Math.cos(yaw);
				double rightZ = -Math.sin(yaw);
				double forwardX = -Math.sin(yaw);
				double forwardZ = Math.cos(yaw);
				yield feet.add(rightX * side + forwardX * forward, entity.getBbHeight() * 0.45,
						rightZ * side + forwardZ * forward);
			}
		};
	}

	void write(FriendlyByteBuf buffer) {
		buffer.writeByte(type.ordinal());
		buffer.writeDouble(x);
		buffer.writeDouble(y);
		buffer.writeDouble(z);
		buffer.writeVarInt(entity + 1);
		buffer.writeByte(anchor.ordinal());
	}

	static BeamEndpoint read(FriendlyByteBuf buffer) {
		Type type = Type.values()[Math.floorMod(buffer.readByte(), Type.values().length)];
		double x = buffer.readDouble();
		double y = buffer.readDouble();
		double z = buffer.readDouble();
		int entity = buffer.readVarInt() - 1;
		Anchor anchor = Anchor.values()[Math.floorMod(buffer.readByte(), Anchor.values().length)];
		return new BeamEndpoint(type, x, y, z, entity, anchor);
	}
}
