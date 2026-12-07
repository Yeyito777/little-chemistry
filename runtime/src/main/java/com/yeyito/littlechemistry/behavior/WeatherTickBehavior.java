package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server every {@code tickInterval} ticks while one of this content's weather events runs in a dimension (or zone). Use {@code weather.randomSurface(...)} to change exposed blocks (acid eroding copper, meteors dropping ore) and {@code weather.exposedPlayers()} for players under open sky in it.
 * {@code weather.id()} says which event.
 */
public interface WeatherTickBehavior extends DynamicBehavior {
	void weatherTick(DynamicWeatherContext weather);
}
