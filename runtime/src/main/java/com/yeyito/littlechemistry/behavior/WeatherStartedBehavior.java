package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server once when one of this content's weather events starts (naturally, by command, or from code).
 * {@code weather.id()} says which event.
 */
public interface WeatherStartedBehavior extends DynamicBehavior {
	void weatherStarted(DynamicWeatherContext weather);
}
