package com.yeyito.littlechemistry.dimension;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * Where a level's own generator wants travellers to arrive (e.g. a generated level's entrances). Registered with
 * {@link RealmArrival#registerPoints}; runs on the server thread and may generate the chunks it inspects.
 */
@FunctionalInterface
public interface RealmArrivalPoints {
	/**
	 * Feet position of an arrival point near {@code near} (its y may be ignored), or null to fall back to the safe-spot
	 * search. {@code tag} names a kind of arrival point an exit asks for (e.g. "entrance"); null means any/default.
	 */
	@Nullable BlockPos arrivalNear(ServerLevel level, BlockPos near, @Nullable String tag);
}
