package com.yeyito.littlechemistry.live;

import java.util.regex.Pattern;

/**
 * Sorts a runtime failure report into "the generated source is wrong" and "this machine cannot run any generated
 * source". Only the first kind goes to a repair agent: repairing correct code for an environment fault only strips
 * features from it (Dec 2026: 48 such repairs removed live features from 24 inventions, and one client whose Java
 * lacked jdk.attach sent 122 inventions to repair, 85 of which were rewritten for nothing).
 */
public final class LiveFailureTriage {
	/** ECJ names the unresolved package root, so these mean the compile class path lacks the mod or the game. */
	private static final Pattern MISSING_ROOT = Pattern.compile(
			"The import (?:com\\.yeyito|net\\.minecraft|net\\.fabricmc|com\\.mojang) cannot be resolved"
					+ "|(?:com\\.yeyito|net\\.minecraft)\\S* cannot be resolved to a (?:type|variable)");
	private static final Pattern GENERATED_TYPE_MISSING = Pattern.compile(
			"\\b(?:Live|LiveFeature|DynamicBehavior|DynamicBlockEntity|DynamicCarrier\\w*) cannot be resolved");

	static final String NO_AGENT = "Could not attach the live hook agent";

	private LiveFailureTriage() {
	}

	public enum Verdict {
		/** The generated source may be at fault; a repair is worth trying. */
		SOURCE,
		/** The reporting machine's compiler cannot see Little Chemistry or Minecraft classes; no source can fix it. */
		BROKEN_CLASSPATH,
		/** The reporting game could not attach the live hook agent, so no live feature can hook anything there. */
		NO_LIVE_HOOKS
	}

	public static Verdict classify(String report) {
		if (report == null) return Verdict.SOURCE;
		// LiveInstrumentation prefixes every attach failure with this; it happens before any generated code runs.
		if (report.contains(NO_AGENT)) return Verdict.NO_LIVE_HOOKS;
		if (!report.contains("Java compilation failed")) return Verdict.SOURCE;
		if (MISSING_ROOT.matcher(report).find()) return Verdict.BROKEN_CLASSPATH;
		// The mod's own API types are always on a working class path; failing to see them is the same fault.
		if (GENERATED_TYPE_MISSING.matcher(report).find() && !report.contains("error: Syntax")) {
			return Verdict.BROKEN_CLASSPATH;
		}
		return Verdict.SOURCE;
	}

	/** What to tell the player whose game cannot run generated features for this reason. */
	public static String advice(Verdict verdict) {
		return switch (verdict) {
			case BROKEN_CLASSPATH -> brokenClasspathAdvice();
			case NO_LIVE_HOOKS -> "this game's Java cannot attach Little Chemistry's live hooks (it lacks the jdk.attach "
					+ "module), so inventions that change the game itself do nothing here. Use Mojang's bundled Java or "
					+ "any full JDK 25 for this instance.";
			case SOURCE -> "the content's source failed here.";
		};
	}

	/** What to tell the player whose game cannot compile generated features. */
	public static String brokenClasspathAdvice() {
		return "this game's Java compiler cannot see Little Chemistry or Minecraft classes, so no generated live "
				+ "feature can run here. Reinstall the mod (one copy in mods/) and restart the game.";
	}
}
