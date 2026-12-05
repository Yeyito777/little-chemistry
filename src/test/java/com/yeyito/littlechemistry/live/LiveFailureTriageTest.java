package com.yeyito.littlechemistry.live;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LiveFailureTriageTest {
	/** The Dec 2026 Mac client report that 48 repairs answered by stripping live features. */
	private static final String BROKEN_CLIENT = """
			Reported by remote client xYeyito
			Where: compiling the live feature on a remote multiplayer client
			Thread: Little Chemistry live client compiler
			java.lang.IllegalArgumentException: Java compilation failed
			Line 1, column 8: error: The import com.yeyito cannot be resolved
			Line 2, column 8: error: The import com.yeyito cannot be resolved
			Line 46, column 53: error: UsePlacedBlockBehavior cannot be resolved to a type
			Line 46, column 77: error: LiveFeature cannot be resolved to a type
			""";

	@Test
	void missingModOrGameClassesAreAnEnvironmentFault() {
		assertEquals(LiveFailureTriage.Verdict.BROKEN_CLASSPATH, LiveFailureTriage.classify(BROKEN_CLIENT));
		assertEquals(LiveFailureTriage.Verdict.BROKEN_CLASSPATH, LiveFailureTriage.classify(
				"Java compilation failed\nLine 3, column 8: error: The import net.minecraft cannot be resolved"));
		assertEquals(LiveFailureTriage.Verdict.BROKEN_CLASSPATH, LiveFailureTriage.classify(
				"Java compilation failed\nLine 9, column 40: error: LiveFeature cannot be resolved to a type"));
	}

	/** The Dec 5 2026 report a Modrinth client without jdk.attach sent for each of 122 inventions. */
	private static final String NO_ATTACH_CLIENT = """
			Reported by remote client Juan_Clean
			Where: LiveFeature.enable (client side)
			Thread: client (render thread)
			java.lang.IllegalStateException: Could not attach the live hook agent: attach helper exited 1: Exception in \
			thread "main" java.lang.NoClassDefFoundError: com/sun/tools/attach/VirtualMachine
			\tat com.yeyito.littlechemistry.agent.Attacher.main(Attacher.java:12)
			\tat knot//com.yeyito.littlechemistry.live.LiveInstrumentation.get(LiveInstrumentation.java:34)
			""";

	@Test
	void aGameThatCannotAttachHooksIsAnEnvironmentFault() {
		assertEquals(LiveFailureTriage.Verdict.NO_HOOK_AGENT, LiveFailureTriage.classify(NO_ATTACH_CLIENT));
		assertEquals(LiveFailureTriage.Verdict.NO_HOOK_AGENT, LiveFailureTriage.classify(
				"java.lang.IllegalStateException: Could not attach the live hook agent: attach helper timed out"));
	}

	@Test
	void ordinarySourceErrorsStillGetRepaired() {
		assertEquals(LiveFailureTriage.Verdict.SOURCE, LiveFailureTriage.classify(
				"Java compilation failed\nLine 12, column 9: error: The method hurtMarked() is undefined for the type Entity"));
		assertEquals(LiveFailureTriage.Verdict.SOURCE, LiveFailureTriage.classify(
				"Where: server tick\njava.lang.NullPointerException: Cannot invoke \"Entity.level()\""));
		assertEquals(LiveFailureTriage.Verdict.SOURCE, LiveFailureTriage.classify(
				"Java compilation failed\nLine 2, column 8: error: The import net.minecraft.world.item.FooItem cannot be resolved"));
	}

	@Test
	void aClientSendsEachEnvironmentFaultOncePerSessionButEverySourceFailure() {
		LiveFailureTriage.SessionReports reports = new LiveFailureTriage.SessionReports();
		String sourceFailure = "Where: server tick\njava.lang.NullPointerException: x";
		assertTrue(reports.shouldSend(NO_ATTACH_CLIENT));
		for (int feature = 0; feature < 100; feature++) {
			assertFalse(reports.shouldSend(NO_ATTACH_CLIENT.replace("Juan_Clean", "feature " + feature)));
		}
		assertTrue(reports.shouldSend(BROKEN_CLIENT));
		assertFalse(reports.shouldSend(BROKEN_CLIENT));
		assertTrue(reports.shouldSend(sourceFailure));
		assertTrue(reports.shouldSend(sourceFailure));
		reports.reset();
		assertTrue(reports.shouldSend(NO_ATTACH_CLIENT));
	}
}
