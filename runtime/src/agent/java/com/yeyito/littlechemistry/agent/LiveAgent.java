package com.yeyito.littlechemistry.agent;

import java.lang.instrument.Instrumentation;

/**
 * Dynamically attached agent. It lives in its own tiny JAR on the system class path, so it publishes the
 * {@link Instrumentation} through the system properties table, which every class loader in the game can read.
 */
public final class LiveAgent {
	public static final String PROPERTY = "littlechemistry.live.instrumentation";

	private LiveAgent() {
	}

	public static void agentmain(String arguments, Instrumentation instrumentation) {
		System.getProperties().put(PROPERTY, instrumentation);
	}

	public static void premain(String arguments, Instrumentation instrumentation) {
		agentmain(arguments, instrumentation);
	}
}
