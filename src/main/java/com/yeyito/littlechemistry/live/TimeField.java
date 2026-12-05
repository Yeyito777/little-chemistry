package com.yeyito.littlechemistry.live;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * A place or a target where time runs at its own rate, made by {@link Live#timeArea}, {@link Live#timeAround} or
 * {@link Live#timeFor}. Rate 0 freezes, 0.5 runs at half speed, 3 runs three ticks per game tick (at most
 * {@link #MAX_RATE}). Overlapping fields multiply. Changes reach every client by themselves. Server thread only.
 */
public interface TimeField {
	double MAX_RATE = 10.0;

	/** What a field changes. All four by default. */
	enum Affects {
		/** Mobs, items, projectiles, vehicles and other entities (with their passengers). */
		ENTITIES,
		/** Furnaces, hoppers, spawners, workstations and other ticking blocks. */
		BLOCK_ENTITIES,
		/** Crop growth, leaf decay, ice melting, fire spread and other random block and fluid ticks. */
		RANDOM_TICKS,
		/** Redstone, fluid flow and other scheduled ticks. These pause at rate 0 but never run faster or slower. */
		SCHEDULED_TICKS
	}

	double rate();

	/** Changes the rate (clamped to 0..{@link #MAX_RATE}). */
	TimeField rate(double rate);

	/** Limits the field to these kinds of ticking. */
	TimeField only(Affects... affects);

	/** Players are left alone unless this is true. Only their server-side ticking changes, never their movement. */
	TimeField includePlayers(boolean include);

	/** Leaves this entity (for example the caster) running at normal speed. */
	TimeField exempt(Entity entity);

	/** Moves or resizes an area field ({@link Live#timeArea}); a radius change for {@link Live#timeAround}. */
	TimeField area(AABB area);

	TimeField radius(double radius);

	/** Ends the field. Fields also end with their feature, and target/anchor fields when that entity dies or unloads. */
	void close();

	boolean isClosed();
}
