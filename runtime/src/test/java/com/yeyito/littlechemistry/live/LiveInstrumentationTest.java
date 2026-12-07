package com.yeyito.littlechemistry.live;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LiveInstrumentationTest {
	/** A JRE without jdk.attach (the Modrinth app's) can still load the agent through HotSpot's attach socket. */
	@Test
	@EnabledOnOs({OS.LINUX, OS.MAC})
	void loadsTheAgentThroughTheAttachSocketWithoutJdkAttach() throws Exception {
		Object previous = System.getProperties().remove(LiveInstrumentation.PROPERTY);
		try {
			Instrumentation instrumentation = LiveInstrumentation.attachThroughSocket(LiveInstrumentation.extractAgent());
			assertNotNull(instrumentation);
			assertTrue(instrumentation.isRetransformClassesSupported());
		} finally {
			if (System.getProperties().get(LiveInstrumentation.PROPERTY) == null && previous != null) {
				System.getProperties().put(LiveInstrumentation.PROPERTY, previous);
			}
		}
	}

	@Test
	void readsWhetherARuntimeHasJdkAttach(@org.junit.jupiter.api.io.TempDir Path home) throws Exception {
		Path java = home.resolve("bin").resolve("java");
		Files.createDirectories(java.getParent());
		Files.createFile(java);
		assertNull(LiveInstrumentation.hasAttachModule(java));
		Files.writeString(home.resolve("release"), "JAVA_VERSION=\"25\"\nMODULES=\"java.base java.instrument\"\n");
		assertEquals(Boolean.FALSE, LiveInstrumentation.hasAttachModule(java));
		Files.writeString(home.resolve("release"), "MODULES=\"java.base java.instrument jdk.attach\"\n");
		assertEquals(Boolean.TRUE, LiveInstrumentation.hasAttachModule(java));
	}

	@Test
	void attachFailuresAreTriagedAsEnvironmentFaults() {
		String report = "Reported by remote client Juan_Clean\nWhere: LiveFeature.enable (client side)\n"
				+ "java.lang.IllegalStateException: " + LiveInstrumentation.FAILURE_PREFIX
				+ ": attach helper exited 1: Exception in thread \"main\" java.lang.NoClassDefFoundError: "
				+ "com/sun/tools/attach/VirtualMachine";
		assertEquals(LiveFailureTriage.Verdict.NO_HOOK_AGENT, LiveFailureTriage.classify(report));
		assertTrue(LiveFailureTriage.isEnvironmentFault(LiveFailureTriage.classify(report)));
		assertFalse(LiveFailureTriage.isEnvironmentFault(LiveFailureTriage.classify(
				"Where: live feature server tick\njava.lang.NullPointerException")));
		assertTrue(LiveRuntime.agentUnavailable(new IllegalStateException("wrapped",
				new LiveInstrumentation.UnavailableException(LiveInstrumentation.FAILURE_PREFIX + ": x", null))));
	}
}
