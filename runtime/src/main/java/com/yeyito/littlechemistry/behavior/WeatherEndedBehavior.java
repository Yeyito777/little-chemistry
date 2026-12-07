package com.yeyito.littlechemistry.behavior;

/**
 * Invoked on the server once when one of this content's weather events ends, is stopped, or its content is replaced.
 * {@code weather.id()} says which event.
 */
public interface WeatherEndedBehavior extends DynamicBehavior {
	void weatherEnded(DynamicWeatherContext weather);
}
