package com.yeyito.littlechemistry.live;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The live runtime's own logger, so it never initializes the mod's registry-owning main class. */
public final class LiveLog {
	public static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/live");

	private LiveLog() {
	}
}
