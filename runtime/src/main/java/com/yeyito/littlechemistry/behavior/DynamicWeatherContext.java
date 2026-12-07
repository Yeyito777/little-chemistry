package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.weather.ActiveWeather;
import com.yeyito.littlechemistry.weather.DynamicWeather;
import com.yeyito.littlechemistry.weather.DynamicWeatherEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One running weather event of this content in one dimension, on the server. Generated behaviors are shared
 * singletons: keep state in the world (blocks, entity data), not in fields.
 */
public record DynamicWeatherContext(ServerLevel level, DynamicContentDefinition definition, DynamicWeatherEvent event,
		ActiveWeather active) {
	/** Which of the content's events this is. */
	public String id() {
		return event.id();
	}

	/** 0..1: ramps up over the fade at the start and down before the end. */
	public float intensity() {
		return active.intensity(level.getGameTime());
	}

	/** Ticks until it ends, -1 when it runs until stopped. */
	public long ticksLeft() {
		return active.end() < 0 ? -1 : Math.max(0, active.end() - level.getGameTime());
	}

	public long elapsedTicks() {
		return Math.max(0, level.getGameTime() - active.start());
	}

	/** True for a local zone (a radius around a block or an entity), false when it covers the dimension. */
	public boolean isZone() {
		return active.zone() != null;
	}

	/** The zone's centre (it follows its entity), or null when it covers the dimension. */
	public @Nullable Vec3 center() {
		ActiveWeather.Zone zone = DynamicWeather.current(active).zone();
		return zone == null ? null : new Vec3(zone.x(), zone.y(), zone.z());
	}

	public float radius() {
		return active.zone() == null ? 0 : active.zone().radius();
	}

	/** Whether the event reaches this position: its dimension, biomes, and zone (not whether the sky is open). */
	public boolean affects(BlockPos pos) {
		return DynamicWeather.affects(level, DynamicWeather.current(active), event, pos);
	}

	/** Whether this entity stands under open sky where the event reaches. */
	public boolean exposed(Entity entity) {
		return DynamicWeather.exposed(level, DynamicWeather.current(active), event, entity);
	}

	/** Players under open sky in it. */
	public List<ServerPlayer> exposedPlayers() {
		return DynamicWeather.exposedPlayers(level, DynamicWeather.current(active), event);
	}

	/** Living entities of a type under open sky in it, within 64 blocks of a player. */
	public <T extends LivingEntity> List<T> exposedEntities(Class<T> type) {
		return DynamicWeather.exposedEntities(level, DynamicWeather.current(active), event, type);
	}

	/**
	 * Up to {@code count} random topmost blocks (the block rain lands on: {@code level.getBlockState(pos)} is the roof,
	 * leaf, or ground; {@code pos.above()} is open air) within {@code range} blocks (max 128) of random players or of
	 * the zone's centre, in loaded chunks where the event reaches.
	 */
	public List<BlockPos> randomSurface(int count, int range) {
		return DynamicWeather.randomSurface(level, DynamicWeather.current(active), event, count, range);
	}

	public RandomSource random() {
		return level.getRandom();
	}

	/** Ends it now (fading out). */
	public void stop() {
		DynamicWeather.stop(active.uid());
	}
}
