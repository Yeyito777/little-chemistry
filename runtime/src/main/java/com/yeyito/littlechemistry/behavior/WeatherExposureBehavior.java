package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.entity.LivingEntity;

/**
 * Invoked on the server every {@code tickInterval} ticks for each living entity standing under open sky where one of
 * this content's weather events runs (within 64 blocks of a player): damage, effects, knockback. {@code weather.id()}
 * says which event; scale by {@code weather.intensity()} so fades are gentle.
 */
public interface WeatherExposureBehavior extends DynamicBehavior {
	void weatherExposed(DynamicWeatherContext weather, LivingEntity entity);
}
