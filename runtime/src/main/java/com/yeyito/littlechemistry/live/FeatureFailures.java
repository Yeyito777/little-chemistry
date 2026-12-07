package com.yeyito.littlechemistry.live;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Collects runtime failures of generated content (live hooks, ticks, callbacks, enable, compile) and hands one report
 * per burst to the repair service: directly on a server or single-player host, over the network from a remote client.
 */
public final class FeatureFailures {
	/** Receives one aggregated failure report for a content name. */
	@FunctionalInterface
	public interface Sink {
		void failed(String name, String report);
	}

	private static final long COLLECT_MILLIS = 1_500;
	private static final int MAX_REPORT_CHARS = 12_000;
	private static final ScheduledExecutorService FLUSH = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Little Chemistry failure reports");
		thread.setDaemon(true);
		return thread;
	});
	private static final Map<String, Burst> BURSTS = new ConcurrentHashMap<>();
	private static volatile Sink serverSink;
	private static volatile Sink clientSink;

	private FeatureFailures() {
	}

	private static final class Burst {
		final String firstReport;
		int count = 1;

		Burst(String firstReport) {
			this.firstReport = firstReport;
		}
	}

	public static void setServerSink(Sink sink) {
		serverSink = sink;
	}

	public static void setClientSink(Sink sink) {
		clientSink = sink;
	}

	/** Reports one failure; repeated failures of the same content within a short window become one report. */
	public static void report(String name, String where, Throwable failure) {
		if (name == null) return;
		// A hot hook can fail thousands of times a second; only the first failure of a burst is formatted.
		Burst running = BURSTS.get(name);
		if (running != null) {
			synchronized (running) {
				running.count++;
			}
			return;
		}
		String side = Thread.currentThread().getName().contains("Render") ? "client (render thread)"
				: Thread.currentThread().getName().contains("Server") ? "server thread" : Thread.currentThread().getName();
		String report = "Where: " + where + "\nThread: " + side + "\n" + stackTrace(failure);
		Burst created = new Burst(report);
		Burst existing = BURSTS.putIfAbsent(name, created);
		if (existing != null) {
			synchronized (existing) {
				existing.count++;
			}
			return;
		}
		FLUSH.schedule(() -> flush(name), COLLECT_MILLIS, TimeUnit.MILLISECONDS);
	}

	private static void flush(String name) {
		Burst burst = BURSTS.remove(name);
		if (burst == null) return;
		String report = burst.firstReport;
		if (burst.count > 1) report += "\n(" + burst.count + " failures of this content in " + COLLECT_MILLIS + " ms)";
		Sink sink = serverSink != null ? serverSink : clientSink;
		if (sink == null) return;
		try {
			sink.failed(name, report);
		} catch (RuntimeException error) {
			LiveLog.LOGGER.warn("Could not report the failure of {} for repair", name, error);
		}
	}

	/** Exception, causes, and the first frames of each, bounded for a model prompt. */
	public static String stackTrace(Throwable failure) {
		StringWriter text = new StringWriter();
		failure.printStackTrace(new PrintWriter(text));
		String full = text.toString();
		StringBuilder kept = new StringBuilder();
		int framesInBlock = 0;
		for (String line : full.split("\n")) {
			boolean frame = line.stripLeading().startsWith("at ");
			if (!frame) framesInBlock = 0;
			else if (++framesInBlock > 25) continue;
			kept.append(line).append('\n');
			if (kept.length() > MAX_REPORT_CHARS) {
				kept.append("…\n");
				break;
			}
		}
		return kept.toString();
	}
}
