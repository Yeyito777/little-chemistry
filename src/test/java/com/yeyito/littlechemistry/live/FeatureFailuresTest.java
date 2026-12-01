package com.yeyito.littlechemistry.live;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeatureFailuresTest {
	@AfterEach
	void reset() {
		FeatureFailures.setServerSink(null);
		FeatureFailures.setClientSink(null);
	}

	@Test
	void aBurstOfFailuresBecomesOneReportForRepair() throws Exception {
		List<String> reports = new CopyOnWriteArrayList<>();
		FeatureFailures.setServerSink((name, report) -> reports.add(name + "|" + report));
		for (int index = 0; index < 5; index++) {
			FeatureFailures.report("springy", "live feature Entity.jump", new IllegalStateException("spring broke"));
		}
		long deadline = System.currentTimeMillis() + 5_000;
		while (reports.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(50);
		Thread.sleep(300);
		assertEquals(1, reports.size());
		String report = reports.getFirst();
		assertTrue(report.startsWith("springy|Where: live feature Entity.jump"));
		assertTrue(report.contains("IllegalStateException: spring broke"));
		assertTrue(report.contains("(5 failures"));
	}

	@Test
	void stackTracesAreBoundedForPrompts() {
		Throwable deep = new RuntimeException("top");
		StackTraceElement[] frames = new StackTraceElement[500];
		for (int index = 0; index < frames.length; index++) {
			frames[index] = new StackTraceElement("Deep", "frame" + index, "Deep.java", index);
		}
		deep.setStackTrace(frames);
		String trace = FeatureFailures.stackTrace(deep);
		assertTrue(trace.contains("frame24"));
		assertTrue(!trace.contains("frame25("));
	}
}
