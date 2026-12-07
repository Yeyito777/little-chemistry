package com.yeyito.littlechemistry.live;

import java.util.regex.Pattern;

/**
 * Sorts a runtime failure report into "the generated source is wrong" and "this machine cannot run any generated
 * source". Only the first kind goes to a repair agent: repairing correct code for an environment fault only strips
 * features from it (Dec 2026: 48 such repairs removed live features from 24 inventions).
 */
public final class LiveFailureTriage {
	/** ECJ names the unresolved package root, so these mean the compile class path lacks the mod or the game. */
	private static final Pattern MISSING_ROOT = Pattern.compile(
			"The import (?:com\\.yeyito|net\\.minecraft|net\\.fabricmc|com\\.mojang) cannot be resolved"
					+ "|(?:com\\.yeyito|net\\.minecraft)\\S* cannot be resolved to a (?:type|variable)");
	private static final Pattern GENERATED_TYPE_MISSING = Pattern.compile(
			"\\b(?:Live|LiveFeature|DynamicBehavior|DynamicBlockEntity|DynamicCarrier\\w*) cannot be resolved");

	private LiveFailureTriage() {
	}

	public enum Verdict {
		/** The generated source may be at fault; a repair is worth trying. */
		SOURCE,
		/** The reporting machine's compiler cannot see Little Chemistry or Minecraft classes; no source can fix it. */
		BROKEN_CLASSPATH,
		/**
		 * The reporting game could not load the hook agent (Dec 2026: a Modrinth JRE without jdk.attach made one
		 * player's client send 116 reports, each of which reopened an agent that could only answer "not a source bug").
		 */
		NO_HOOK_AGENT
	}

	/** True for verdicts that no change to generated source can fix: tell the player, never repair. */
	public static boolean isEnvironmentFault(Verdict verdict) {
		return verdict != Verdict.SOURCE;
	}

	public static Verdict classify(String report) {
		if (report != null && report.contains(LiveInstrumentation.FAILURE_PREFIX)) return Verdict.NO_HOOK_AGENT;
		if (report == null || !report.contains("Java compilation failed")) return Verdict.SOURCE;
		if (MISSING_ROOT.matcher(report).find()) return Verdict.BROKEN_CLASSPATH;
		// The mod's own API types are always on a working class path; failing to see them is the same fault.
		if (GENERATED_TYPE_MISSING.matcher(report).find() && !report.contains("error: Syntax")) {
			return Verdict.BROKEN_CLASSPATH;
		}
		return Verdict.SOURCE;
	}

	/**
	 * Which failure reports a client sends to its server in one session: every source failure, but only the first of
	 * each environment fault. One game without jdk.attach used to send a report for every live feature it enabled
	 * (100+ per join), though the server tells the player once and never repairs them.
	 */
	public static final class SessionReports {
		private final java.util.Set<Verdict> sent = java.util.concurrent.ConcurrentHashMap.newKeySet();

		/** True when {@code report} should go to the server; records an environment fault as sent. */
		public boolean shouldSend(String report) {
			Verdict verdict = classify(report);
			return !isEnvironmentFault(verdict) || sent.add(verdict);
		}

		/** A new server session: environment faults are reported again. */
		public void reset() {
			sent.clear();
		}
	}

	/** What to tell the player whose game cannot run the verdict's features. */
	public static String advice(Verdict verdict) {
		return verdict == Verdict.NO_HOOK_AGENT ? noHookAgentAdvice() : brokenClasspathAdvice();
	}

	public static String noHookAgentAdvice() {
		return "this game's Java runtime cannot load the live hook agent (it lacks the jdk.attach module), so "
				+ "inventions that change game code do not work here. Use the launcher's default Java (Mojang's runtime) "
				+ "or a full JDK 25, then restart the game.";
	}

	/** What to tell the player whose game cannot compile generated features. */
	public static String brokenClasspathAdvice() {
		return "this game's Java compiler cannot see Little Chemistry or Minecraft classes, so no generated live "
				+ "feature can run here. Reinstall the mod (one copy in mods/) and restart the game.";
	}
}
